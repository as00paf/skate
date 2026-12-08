#!/usr/bin/env python3
"""
Splits the default skater assets/Models/james.glb into named body-part meshes (AST-66, GPL-24 §6.3), so clothing can
hide what it covers through `hidesParts`. It runs on the converted original, which git keeps (it refuses an already
split file); this reproduces the committed assets/Models/james.glb byte for byte:

    git show 9377ecfb1:assets/Models/james.glb > james_original.glb
    python3 -I tools/scripts/split_james.py james_original.glb assets/Models/james.glb

The COLLADA2GLTF conversion left one mesh with three primitives (materials Ch06_body, Ch06_eyelashes, Ch06_body1)
that all draw the same triangles, so the body is drawn three times. The split keeps one copy and assigns each triangle
to a part by the joint with the most summed skin weight over its three vertices (PARTS). Each part becomes its own
glTF mesh, named after the part (the name `MeshPart.name` gets on import), drawn by its own node with the same skin.
Vertices are copied into each part they are used by, with their attributes unchanged: positions, normals, UVs, joint
indices and weights. The skeleton, the skin and its inverse bind matrices are untouched, so animations and sockets
work as before. Only the body material and its texture are kept (the other two primitives drew the same surface).
"""
import json
import struct
import sys

# Part name -> Mixamo joints (without the `mixamorig9_` prefix) whose triangles it gets. Order is the output order.
PARTS = {
    "head": ["Neck", "Head", "HeadTop_End"],
    "torso": ["Spine", "Spine1", "Spine2", "LeftShoulder", "RightShoulder"],
    "hips": ["Hips"],
    "upper_arm_left": ["LeftArm"],
    "forearm_left": ["LeftForeArm"],
    "hand_left": ["LeftHand"],
    "upper_arm_right": ["RightArm"],
    "forearm_right": ["RightForeArm"],
    "hand_right": ["RightHand"],
    "thigh_left": ["LeftUpLeg"],
    "shin_left": ["LeftLeg"],
    "foot_left": ["LeftFoot", "LeftToeBase", "LeftToe_End"],
    "thigh_right": ["RightUpLeg"],
    "shin_right": ["RightLeg"],
    "foot_right": ["RightFoot", "RightToeBase", "RightToe_End"],
}
FINGERS = ("Thumb", "Index", "Middle", "Ring", "Pinky")
COMPONENTS = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}
FORMATS = {5121: "B", 5123: "H", 5125: "I", 5126: "f"}


def part_of(joint):
    name = joint.split("_", 1)[1] if joint.startswith("mixamorig") else joint
    for side in ("Left", "Right"):
        if name.startswith(side + "Hand") and name[len(side) + 4:].startswith(FINGERS):
            return "hand_" + side.lower()
    for part, joints in PARTS.items():
        if name in joints:
            return part
    raise SystemExit("joint %s has no part" % joint)


def load(path):
    data = open(path, "rb").read()
    magic, _, _ = struct.unpack_from("<III", data, 0)
    assert magic == 0x46546C67, "not a GLB"
    json_len = struct.unpack_from("<I", data, 12)[0]
    doc = json.loads(data[20:20 + json_len])
    bin_start = 20 + json_len + 8
    return doc, data[bin_start:bin_start + struct.unpack_from("<I", data, 20 + json_len)[0]]


def read(doc, blob, index):
    acc = doc["accessors"][index]
    view = doc["bufferViews"][acc["bufferView"]]
    n, fmt = COMPONENTS[acc["type"]], FORMATS[acc["componentType"]]
    stride = view.get("byteStride", n * struct.calcsize(fmt))
    base = view.get("byteOffset", 0) + acc.get("byteOffset", 0)
    return [struct.unpack_from("<%d%s" % (n, fmt), blob, base + i * stride) for i in range(acc["count"])]


def split(doc, blob):
    if len(doc["meshes"]) != 1:
        raise SystemExit("expected the converted original (one mesh); this file is already split")
    prims = doc["meshes"][0]["primitives"]
    indices = [read(doc, blob, p["indices"]) for p in prims]
    first = {k: read(doc, blob, v) for k, v in prims[0]["attributes"].items()}
    if any(i != indices[0] for i in indices) or any(
            p["attributes"].keys() != first.keys() or any(read(doc, blob, p["attributes"][k]) != first[k] for k in first)
            for p in prims):
        raise SystemExit("the primitives differ: this script only removes identical copies")
    attrs = first
    skin = doc["skins"][0]
    joint_names = [doc["nodes"][j]["name"] for j in skin["joints"]]
    tris = [tuple(x[0] for x in indices[0][t:t + 3]) for t in range(0, len(indices[0]), 3)]

    by_part = {p: [] for p in PARTS}
    for tri in tris:
        weight = {}
        for v in tri:
            for j, w in zip(attrs["JOINTS_0"][v], attrs["WEIGHTS_0"][v]):
                if w > 0:
                    weight[j] = weight.get(j, 0.0) + w
        joint = max(sorted(weight), key=lambda j: weight[j])
        by_part[part_of(joint_names[joint])].append(tri)
    return attrs, by_part, prims[0]["material"]


def write(doc, blob, attrs, by_part, material, out):
    mesh_accessors = {i for p in doc["meshes"][0]["primitives"] for i in list(p["attributes"].values()) + [p["indices"]]}
    keep_material = doc["materials"][material]
    texture = doc["textures"][keep_material["pbrMetallicRoughness"]["baseColorTexture"]["index"]]
    image = doc["images"][texture["source"]]

    new_bin, views, accessors = bytearray(), [], []

    def add_view(data, target=None):
        while len(new_bin) % 4:
            new_bin.append(0)
        view = {"buffer": 0, "byteOffset": len(new_bin), "byteLength": len(data)}
        if target:
            view["target"] = target
        views.append(view)
        new_bin.extend(data)
        return len(views) - 1

    def copy_view(index):
        old = doc["bufferViews"][index]
        start = old.get("byteOffset", 0)
        v = add_view(blob[start:start + old["byteLength"]], old.get("target"))
        if "byteStride" in old:
            views[v]["byteStride"] = old["byteStride"]
        return v

    # Skin inverse bind matrices, copied as they are.
    ibm = dict(doc["accessors"][skin_ibm(doc)])
    ibm["bufferView"] = copy_view(ibm["bufferView"])
    accessors.append(ibm)
    image = dict(image)
    image["bufferView"] = copy_view(image["bufferView"])

    def add_accessor(rows, kind, ctype, target, bounds=False):
        n, fmt = COMPONENTS[kind], FORMATS[ctype]
        flat = [x for row in rows for x in row]
        acc = {"bufferView": add_view(struct.pack("<%d%s" % (len(flat), fmt), *flat), target), "componentType": ctype,
               "count": len(rows), "type": kind}
        if bounds:
            acc["min"] = [min(r[k] for r in rows) for k in range(n)]
            acc["max"] = [max(r[k] for r in rows) for k in range(n)]
        accessors.append(acc)
        return len(accessors) - 1

    meshes = []
    for part, tris in by_part.items():
        if not tris:
            raise SystemExit("part %s got no triangles" % part)
        remap, order = {}, []
        for tri in tris:
            for v in tri:
                if v not in remap:
                    remap[v] = len(order)
                    order.append(v)
        prim = {"attributes": {
            "POSITION": add_accessor([attrs["POSITION"][v] for v in order], "VEC3", 5126, 34962, bounds=True),
            "NORMAL": add_accessor([attrs["NORMAL"][v] for v in order], "VEC3", 5126, 34962),
            "TEXCOORD_0": add_accessor([attrs["TEXCOORD_0"][v] for v in order], "VEC2", 5126, 34962),
            "JOINTS_0": add_accessor([attrs["JOINTS_0"][v] for v in order], "VEC4", 5123, 34962),
            "WEIGHTS_0": add_accessor([attrs["WEIGHTS_0"][v] for v in order], "VEC4", 5126, 34962),
        }, "material": 0, "mode": 4}
        index_type = 5123 if len(order) < 65536 else 5125
        prim["indices"] = add_accessor([(remap[v],) for tri in tris for v in tri], "SCALAR", index_type, 34963)
        meshes.append({"name": part, "primitives": [prim]})
    while len(new_bin) % 4:
        new_bin.append(0)

    nodes = [dict(n) for n in doc["nodes"]]
    holder = next(i for i, n in enumerate(nodes) if "mesh" in n)
    parent = next(i for i, n in enumerate(nodes) if holder in n.get("children", []))
    template = nodes[holder]
    nodes[holder] = dict(template, mesh=0, name="%s_%s" % (template["name"], meshes[0]["name"]))
    for m in range(1, len(meshes)):
        nodes.append(dict(template, mesh=m, name="%s_%s" % (template["name"], meshes[m]["name"])))
        nodes[parent] = dict(nodes[parent], children=nodes[parent]["children"] + [len(nodes) - 1])

    new_skin = dict(doc["skins"][0], inverseBindMatrices=0)
    out_doc = {k: v for k, v in doc.items() if k not in ("accessors", "bufferViews", "buffers", "meshes", "nodes", "skins",
                                                         "materials", "textures", "images")}
    out_doc.update({
        "asset": dict(doc["asset"], generator="COLLADA2GLTF, split by tools/scripts/split_james.py"),
        "nodes": nodes, "meshes": meshes, "skins": [new_skin],
        "materials": [dict(keep_material, pbrMetallicRoughness=dict(keep_material["pbrMetallicRoughness"], baseColorTexture=dict(
            keep_material["pbrMetallicRoughness"]["baseColorTexture"], index=0)))],
        "textures": [dict(texture, source=0)], "images": [image],
        "accessors": accessors, "bufferViews": views, "buffers": [{"byteLength": len(new_bin)}],
    })
    if skin_ibm(doc) in mesh_accessors:
        raise SystemExit("inverse bind matrices share an accessor with the mesh")
    text = json.dumps(out_doc, separators=(",", ":")).encode("utf-8")
    text += b" " * (-len(text) % 4)
    total = 12 + 8 + len(text) + 8 + len(new_bin)
    with open(out, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total))
        f.write(struct.pack("<II", len(text), 0x4E4F534A) + text)
        f.write(struct.pack("<II", len(new_bin), 0x004E4942) + bytes(new_bin))
    return {m["name"]: len(by_part[m["name"]]) for m in meshes}


def skin_ibm(doc):
    return doc["skins"][0]["inverseBindMatrices"]


def main(src, dst):
    doc, blob = load(src)
    attrs, by_part, material = split(doc, blob)
    counts = write(doc, blob, attrs, by_part, material, dst)
    for part, n in counts.items():
        print("%-16s %6d triangles" % (part, n))
    print("total %d triangles" % sum(counts.values()))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    main(sys.argv[1], sys.argv[2])
