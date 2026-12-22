#!/usr/bin/env python3
"""
Moves the default skater's own cap and headphones out of the `head` part of assets/Models/james.glb into a new part,
`headwear`, so a hat can replace them through its item's `hidesParts` (GPL-117).

The cap, the headband and the ear cups are loose pieces of the head mesh: a piece is a set of triangles joined by
shared positions, and WORN tells the worn ones by their bounds. Under them the head has its ears but no crown,
so whatever hides `headwear` must cover the top of the head. Every vertex keeps its attributes; the other parts, the
skeleton, the skin and the texture are copied unchanged, and `headwear` is added as the last mesh. The input is the
model before the split, which git keeps (an already split file is refused):

    git show 4e4a88296:assets/Models/james.glb > james_head.glb
    python3 -I tools/scripts/james_headwear.py james_head.glb assets/Models/james.glb     (standard library only)
"""
import json
import struct
import sys

COMPONENTS = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}
FORMATS = {5121: "B", 5123: "H", 5125: "I", 5126: "f"}
ATTRIBUTES = (("POSITION", "VEC3", 5126), ("NORMAL", "VEC3", 5126), ("TEXCOORD_0", "VEC2", 5126),
              ("JOINTS_0", "VEC4", 5123), ("WEIGHTS_0", "VEC4", 5126))
# Lowest and highest y, and |x| reach, of the loose pieces that are worn: cap, headband, ear cups, their plates.
WORN = (("cap", 1.700, 1.815, 0.0, 0.085), ("headband", 1.720, 1.830, 0.100, 0.115),
        ("ear cup", 1.630, 1.735, 0.110, 0.116), ("plate", 1.690, 1.726, 0.110, 0.114))
PIECES = 6


def load(path):
    data = open(path, "rb").read()
    json_len = struct.unpack_from("<I", data, 12)[0]
    doc = json.loads(data[20:20 + json_len])
    start = 20 + json_len + 8
    return doc, data[start:start + struct.unpack_from("<I", data, 20 + json_len)[0]]


def read(doc, blob, index):
    acc = doc["accessors"][index]
    view = doc["bufferViews"][acc["bufferView"]]
    n, fmt = COMPONENTS[acc["type"]], FORMATS[acc["componentType"]]
    stride = view.get("byteStride", n * struct.calcsize(fmt))
    base = view.get("byteOffset", 0) + acc.get("byteOffset", 0)
    return [struct.unpack_from("<%d%s" % (n, fmt), blob, base + i * stride) for i in range(acc["count"])]


def pieces(positions, triangles):
    parent = list(range(len(positions)))

    def root(v):
        while parent[v] != v:
            parent[v] = parent[parent[v]]
            v = parent[v]
        return v

    seen = {}
    for v, p in enumerate(positions):
        parent[root(v)] = root(seen.setdefault(tuple(round(c, 4) for c in p), v))
    for a, b, c in triangles:
        parent[root(a)] = root(b)
        parent[root(b)] = root(c)
    found = {}
    for tri in triangles:
        found.setdefault(root(tri[0]), []).append(tri)
    return list(found.values())


def is_worn(positions, piece):
    ys = [positions[v][1] for tri in piece for v in tri]
    reach = max(abs(positions[v][0]) for tri in piece for v in tri)
    return len(piece) > 40 and any(
        min(ys) >= low and max(ys) <= high and narrow <= reach <= wide for _, low, high, narrow, wide in WORN)


def main(src, dst):
    doc, blob = load(src)
    names = [m["name"] for m in doc["meshes"]]
    if "headwear" in names:
        raise SystemExit("this file is already split")
    head = names.index("head")
    prim = doc["meshes"][head]["primitives"][0]
    attrs = {name: read(doc, blob, prim["attributes"][name]) for name, _, _ in ATTRIBUTES}
    flat = [i[0] for i in read(doc, blob, prim["indices"])]
    triangles = [tuple(flat[t:t + 3]) for t in range(0, len(flat), 3)]
    worn = [p for p in pieces(attrs["POSITION"], triangles) if is_worn(attrs["POSITION"], p)]
    if len(worn) != PIECES:
        raise SystemExit("expected %d worn pieces, found %d" % (PIECES, len(worn)))
    worn_triangles = {tri for piece in worn for tri in piece}

    replaced = set(prim["attributes"].values()) | {prim["indices"]}
    out, views, accessors, moved = bytearray(), [], [], {}

    def add_view(data, source):
        while len(out) % 4:
            out.append(0)
        views.append(dict(source, buffer=0, byteOffset=len(out), byteLength=len(data)))
        out.extend(data)
        return len(views) - 1

    kept_views = {}
    for index, acc in enumerate(doc["accessors"]):
        if index in replaced:
            continue
        old = doc["bufferViews"][acc["bufferView"]]
        if acc["bufferView"] not in kept_views:
            start = old.get("byteOffset", 0)
            kept_views[acc["bufferView"]] = add_view(blob[start:start + old["byteLength"]], old)
        moved[index] = len(accessors)
        accessors.append(dict(acc, bufferView=kept_views[acc["bufferView"]]))

    def add_accessor(rows, kind, ctype, target):
        values = [x for row in rows for x in row]
        data = struct.pack("<%d%s" % (len(values), FORMATS[ctype]), *values)
        acc = {"bufferView": add_view(data, {"target": target}), "componentType": ctype, "count": len(rows), "type": kind}
        if kind == "VEC3":
            acc["min"] = [min(r[k] for r in rows) for k in range(3)]
            acc["max"] = [max(r[k] for r in rows) for k in range(3)]
        accessors.append(acc)
        return len(accessors) - 1

    def mesh(name, tris):
        order = list(dict.fromkeys(v for tri in tris for v in tri))
        remap = {v: i for i, v in enumerate(order)}
        attributes = {a: add_accessor([attrs[a][v] for v in order], kind, ctype, 34962) for a, kind, ctype in ATTRIBUTES}
        indices = add_accessor([(remap[v],) for tri in tris for v in tri], "SCALAR", 5123, 34963)
        return {"name": name, "primitives": [dict(prim, attributes=attributes, indices=indices)]}

    meshes = [dict(m, primitives=[dict(p, indices=moved.get(p["indices"]), attributes={
        k: moved.get(v) for k, v in p["attributes"].items()}) for p in m["primitives"]]) for m in doc["meshes"]]
    meshes[head] = mesh("head", [t for t in triangles if t not in worn_triangles])
    meshes.append(mesh("headwear", [t for t in triangles if t in worn_triangles]))

    nodes = list(doc["nodes"])
    holder = next(i for i, n in enumerate(nodes) if n.get("mesh") == head)
    parent = next(i for i, n in enumerate(nodes) if holder in n.get("children", []))
    nodes.append(dict(nodes[holder], mesh=len(meshes) - 1, name=nodes[holder]["name"].replace("head", "headwear")))
    nodes[parent] = dict(nodes[parent], children=nodes[parent]["children"] + [len(nodes) - 1])
    images = []
    for image in doc["images"]:
        old = doc["bufferViews"][image["bufferView"]]
        start = old.get("byteOffset", 0)
        images.append(dict(image, bufferView=add_view(blob[start:start + old["byteLength"]], old)))
    skins = [dict(s, inverseBindMatrices=moved[s["inverseBindMatrices"]]) for s in doc["skins"]]
    while len(out) % 4:
        out.append(0)

    doc.update(meshes=meshes, nodes=nodes, images=images, skins=skins, accessors=accessors, bufferViews=views,
               buffers=[{"byteLength": len(out)}])
    text = json.dumps(doc, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    with open(dst, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, 28 + len(text) + len(out)))
        f.write(struct.pack("<II", len(text), 0x4E4F534A) + text)
        f.write(struct.pack("<II", len(out), 0x004E4942) + bytes(out))
    print("head %d, headwear %d triangles" % (len(triangles) - len(worn_triangles), len(worn_triangles)))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    main(sys.argv[1], sys.argv[2])
