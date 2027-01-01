#!/usr/bin/env python3
"""GPL-28 (GPL-24f), AST-131: builds assets/Models/skate_jacket.glb, a placeholder skinned jacket for the skater.

The jacket is cut from the hoodie of the James body (assets/Models/james.glb), all of it but the sleeves past
CUFF_X, and pushed out along its normals by INFLATE metres. It keeps James's skeleton (nodes, skin, inverse bind
matrices), so it is "exported on the same rig" as the body (GPL-24 §6.3): the engine remaps its joints by bone name and
skins it with the body's palette. One plain material, "jacket", no texture, seen from both sides because its lower part
swings as cloth.

Usage: python3 tools/scripts/skate_jacket.py [james.glb] [out.glb]   (standard library and james_headwear.py beside it)
"""
import json
import struct
import sys

from james_headwear import pieces

INFLATE = 0.012
CUFF_X = 0.675
HOODIE_TRIANGLES = 13988
MATERIAL = "Ch06_body"
HEADWEAR = "headwear"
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

    pos, nrm, uv, jnt, wgt, triangles = [], [], [], [], [], []
    for mesh in doc["meshes"]:
        prim = mesh["primitives"][0]
        if doc["materials"][prim["material"]]["name"] != MATERIAL or mesh["name"] == HEADWEAR:
            continue
        first, attr = len(pos), prim["attributes"]
        for rows, name in ((pos, "POSITION"), (nrm, "NORMAL"), (uv, "TEXCOORD_0"), (jnt, "JOINTS_0"), (wgt, "WEIGHTS_0")):
            rows += accessor(doc, data, bin_start, attr[name])
        idx = [i[0] + first for i in accessor(doc, data, bin_start, prim["indices"])]
        triangles += [tuple(idx[t:t + 3]) for t in range(0, len(idx), 3)]
    ibm = accessor(doc, data, bin_start, skin["inverseBindMatrices"])
    hoodie = [p for p in pieces(pos, triangles) if len(p) == HOODIE_TRIANGLES]
    if not hoodie:
        raise SystemExit("no hoodie of %d triangles in %s" % (HOODIE_TRIANGLES, src))

    place = [tuple(round(c, 4) for c in p) for p in pos]
    outward = {}
    for tri in hoodie[0]:
        for v in tri:
            total = outward.setdefault(place[v], [0.0, 0.0, 0.0])
            for k in range(3):
                total[k] += nrm[v][k]

    def pushed(v):
        n = outward[place[v]]
        length = max(sum(c * c for c in n) ** 0.5, 1e-9)
        return [pos[v][k] + n[k] / length * INFLATE for k in range(3)]

    def corner(v):
        return pushed(v), nrm[v], uv[v], {j: w for j, w in zip(jnt[v], wgt[v]) if w > 0}

    def between(a, b):
        t = (CUFF_X - abs(a[0][0])) / (abs(b[0][0]) - abs(a[0][0]))
        mix = [[x + (y - x) * t for x, y in zip(a[k], b[k])] for k in range(3)]
        shares = {j: a[3].get(j, 0) * (1 - t) + b[3].get(j, 0) * t for j in {**a[3], **b[3]}}
        top = sorted(shares.items(), key=lambda s: -s[1])[:4]
        total = sum(w for _, w in top)
        return mix[0], mix[1], mix[2], {j: w / total for j, w in top}

    corners, remap, faces = [], {}, []

    def index_of(key, make):
        if key not in remap:
            remap[key] = len(corners)
            corners.append(make())
        return remap[key]

    for tri in hoodie[0]:
        loop = []
        for a, b in zip(tri, tri[1:] + tri[:1]):
            inside = [abs(pushed(v)[0]) <= CUFF_X for v in (a, b)]
            if inside[0]:
                loop.append(index_of(a, lambda: corner(a)))
            if inside[0] != inside[1]:
                low, high = min(a, b), max(a, b)
                loop.append(index_of((low, high), lambda: between(corner(low), corner(high))))
        faces += [[loop[0], loop[k], loop[k + 1]] for k in range(1, len(loop) - 1)]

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

    a_pos = add([c[0] for c in corners], "f", "VEC3", 5126, 34962, minmax=True)
    a_nrm = add([c[1] for c in corners], "f", "VEC3", 5126, 34962)
    a_uv = add([c[2] for c in corners], "f", "VEC2", 5126, 34962)
    a_jnt = add([(list(c[3]) + [0] * 4)[:4] for c in corners], "H", "VEC4", 5123, 34962)
    a_wgt = add([(list(c[3].values()) + [0.0] * 4)[:4] for c in corners], "f", "VEC4", 5126, 34962)
    a_idx = add([[i] for tri in faces for i in tri], "I", "SCALAR", 5125, 34963)
    a_ibm = add(ibm, "f", "MAT4", 5126)

    worn = next(i for i, n in enumerate(doc["nodes"]) if "mesh" in n)
    nodes = [{k: v for k, v in n.items() if k not in ("mesh", "skin")} for n in doc["nodes"]]
    nodes[worn].update(mesh=0, skin=0, name="Jacket")

    jacket = {
        "asset": {"version": "2.0", "generator": "skate tools/scripts/skate_jacket.py"},
        "scene": 0,
        "scenes": doc["scenes"],
        "nodes": nodes,
        "skins": [{"joints": skin["joints"], "inverseBindMatrices": a_ibm, "name": "JacketSkin"}],
        "meshes": [{"name": "Jacket", "primitives": [{
            "attributes": {"POSITION": a_pos, "NORMAL": a_nrm, "TEXCOORD_0": a_uv, "JOINTS_0": a_jnt, "WEIGHTS_0": a_wgt},
            "indices": a_idx, "material": 0}]}],
        "materials": [{"name": "jacket", "doubleSided": True, "pbrMetallicRoughness": {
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
    print(f"{out}: {len(corners)} vertices, {len(faces)} triangles, {total} bytes")


if __name__ == "__main__":
    main()
