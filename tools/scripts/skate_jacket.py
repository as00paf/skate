#!/usr/bin/env python3
"""GPL-28 (GPL-24f): builds assets/Models/skate_jacket.glb, a placeholder skinned jacket for the skater.

The jacket is cut from the James body (assets/Models/james.glb): the triangles skinned to the spine, shoulders, upper
arms and forearms, above the waist, pushed out along their normals by INFLATE metres. It keeps James's skeleton
(nodes, skin, inverse bind matrices), so it is "exported on the same rig" as the body (GPL-24 §6.3): the engine
remaps its joints by bone name and skins it with the body's palette. One plain material, "jacket", no texture.

Usage: python3 tools/scripts/skate_jacket.py [james.glb] [out.glb]   (standard library only)
"""
import json
import struct
import sys

INFLATE = 0.012
WAIST_Y = 0.98
# Bones the jacket follows: spine, shoulders, upper arms, forearms (mixamorig9_*, by name suffix).
JACKET_BONES = ("Hips", "Spine", "Spine1", "Spine2", "LeftShoulder", "LeftArm", "LeftForeArm",
                "RightShoulder", "RightArm", "RightForeArm")
MIN_JACKET_WEIGHT = 0.6
COLOR = [0.12, 0.2, 0.42, 1.0]


def srgb_to_linear(color):
    """glTF colour factors are linear; the colours above are authored in sRGB, as Material holds them."""
    def lin(c):
        return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4
    return [round(lin(c), 4) for c in color[:3]] + [color[3]]


def read_glb(path):
    data = open(path, "rb").read()
    json_len = struct.unpack_from("<I", data, 12)[0]
    doc = json.loads(data[20:20 + json_len])
    bin_start = 20 + json_len + 8
    return doc, data, bin_start


def accessor(doc, data, bin_start, index):
    a = doc["accessors"][index]
    view = doc["bufferViews"][a["bufferView"]]
    count = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}[a["type"]]
    fmt = {5121: "B", 5123: "H", 5125: "I", 5126: "f"}[a["componentType"]]
    size = struct.calcsize(fmt)
    stride = view.get("byteStride", count * size)
    start = bin_start + view.get("byteOffset", 0) + a.get("byteOffset", 0)
    return [struct.unpack_from("<" + fmt * count, data, start + i * stride) for i in range(a["count"])]


def main():
    src = sys.argv[1] if len(sys.argv) > 1 else "assets/Models/james.glb"
    out = sys.argv[2] if len(sys.argv) > 2 else "assets/Models/skate_jacket.glb"
    doc, data, bin_start = read_glb(src)
    skin = doc["skins"][0]
    joint_names = [doc["nodes"][n]["name"] for n in skin["joints"]]
    jacket_joints = {i for i, name in enumerate(joint_names) if name.split("_", 1)[-1] in JACKET_BONES}

    prim = doc["meshes"][0]["primitives"][0]
    attr = prim["attributes"]
    pos = accessor(doc, data, bin_start, attr["POSITION"])
    nrm = accessor(doc, data, bin_start, attr["NORMAL"])
    uv = accessor(doc, data, bin_start, attr["TEXCOORD_0"])
    jnt = accessor(doc, data, bin_start, attr["JOINTS_0"])
    wgt = accessor(doc, data, bin_start, attr["WEIGHTS_0"])
    idx = [i[0] for i in accessor(doc, data, bin_start, prim["indices"])]
    ibm = accessor(doc, data, bin_start, skin["inverseBindMatrices"])

    def on_jacket(v):
        w = sum(wgt[v][k] for k in range(4) if jnt[v][k] in jacket_joints)
        return w >= MIN_JACKET_WEIGHT and pos[v][1] >= WAIST_Y

    remap, triangles = {}, []
    for t in range(0, len(idx), 3):
        tri = idx[t:t + 3]
        if all(on_jacket(v) for v in tri):
            triangles.append([remap.setdefault(v, len(remap)) for v in tri])
    order = sorted(remap, key=remap.get)

    positions = [[pos[v][k] + nrm[v][k] * INFLATE for k in range(3)] for v in order]
    blob = bytearray()
    views, accessors = [], []

    def add(values, fmt, kind, component, target=None, minmax=False):
        while len(blob) % 4:
            blob.append(0)
        offset = len(blob)
        for v in values:
            blob.extend(struct.pack("<" + fmt * len(v), *v))
        view = {"buffer": 0, "byteOffset": offset, "byteLength": len(blob) - offset}
        if target:
            view["target"] = target
        views.append(view)
        acc = {"bufferView": len(views) - 1, "componentType": component, "count": len(values), "type": kind}
        if minmax:
            acc["min"] = [min(v[k] for v in values) for k in range(len(values[0]))]
            acc["max"] = [max(v[k] for v in values) for k in range(len(values[0]))]
        accessors.append(acc)
        return len(accessors) - 1

    a_pos = add(positions, "f", "VEC3", 5126, 34962, minmax=True)
    a_nrm = add([nrm[v] for v in order], "f", "VEC3", 5126, 34962)
    a_uv = add([uv[v] for v in order], "f", "VEC2", 5126, 34962)
    a_jnt = add([jnt[v] for v in order], "H", "VEC4", 5123, 34962)
    a_wgt = add([wgt[v] for v in order], "f", "VEC4", 5126, 34962)
    a_idx = add([[i] for tri in triangles for i in tri], "I", "SCALAR", 5125, 34963)
    a_ibm = add(ibm, "f", "MAT4", 5126)

    jacket = {
        "asset": {"version": "2.0", "generator": "skate tools/scripts/skate_jacket.py"},
        "scene": 0,
        "scenes": doc["scenes"],
        "nodes": doc["nodes"],
        "skins": [{"joints": skin["joints"], "inverseBindMatrices": a_ibm, "name": "JacketSkin"}],
        "meshes": [{"name": "Jacket", "primitives": [{
            "attributes": {"POSITION": a_pos, "NORMAL": a_nrm, "TEXCOORD_0": a_uv, "JOINTS_0": a_jnt, "WEIGHTS_0": a_wgt},
            "indices": a_idx, "material": 0}]}],
        "materials": [{"name": "jacket", "pbrMetallicRoughness": {
            "baseColorFactor": srgb_to_linear(COLOR), "metallicFactor": 0.0, "roughnessFactor": 0.85}}],
        "accessors": accessors,
        "bufferViews": views,
        "buffers": [{"byteLength": len(blob)}],
    }
    text = json.dumps(jacket, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    blob += b"\0" * (-len(blob) % 4)
    total = 12 + 8 + len(text) + 8 + len(blob)
    with open(out, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total))
        f.write(struct.pack("<II", len(text), 0x4E4F534A) + text)
        f.write(struct.pack("<II", len(blob), 0x004E4942) + bytes(blob))
    print(f"{out}: {len(order)} vertices, {len(triangles)} triangles, {total} bytes")


if __name__ == "__main__":
    main()
