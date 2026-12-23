#!/usr/bin/env python3
"""Builds the Feature Showcase's cloth models: ShowcaseCape.glb, ShowcaseFlag.glb and ShowcaseFlagPole.glb.

The cape is a mantle cut from the James torso (assets/Models/james.glb) above MANTLE_Y and pushed out along its normals,
with a sheet hanging behind the back from the upper spine; it keeps James's skeleton, so the engine wears it by bone name.
The flag and its pole share a skeleton of one bone, "Pole". Both lie on their side: the pole runs along +X and the flag
hangs toward -Y, because a cloth is pinned along its top edge. A quarter turn about Z stands them up. Every sheet has two
faces with opposite winding, one per side. Plain materials, no textures.

Usage: python3 -I tools/scripts/showcase_cloth.py <james.glb> <out folder>
Dependencies: the standard library, and skate_jacket.py (`skate_jacket`) next to it.
"""
import json
import math
import os
import struct
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from skate_jacket import accessor, read_glb, srgb_to_linear  # noqa: E402

MANTLE_Y = 1.43
MANTLE_INFLATE = 0.018
SHEET_TOP = 1.52
SHEET_BOTTOM = 0.32
SHEET_HALF_TOP = 0.23
SHEET_HALF_BOTTOM = 0.36
CAPE_COLOR = [0.62, 0.08, 0.12, 1.0]
LINING_COLOR = [0.85, 0.62, 0.2, 1.0]

POLE_LENGTH = 3.6
POLE_RADIUS = 0.035
KNOB_RADIUS = 0.08
FLAG_FROM = 2.45
FLAG_TO = 3.5
FLAG_LENGTH = 1.6
POLE_COLOR = [0.75, 0.76, 0.78, 1.0]
KNOB_COLOR = [0.85, 0.62, 0.2, 1.0]
FLAG_COLOR = [0.05, 0.45, 0.5, 1.0]
BAND_COLOR = [0.95, 0.93, 0.86, 1.0]
IDENTITY = [1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]


class Part:
    def __init__(self, name, color, roughness=0.85):
        self.name, self.color, self.roughness = name, color, roughness
        self.vertices, self.triangles = [], []

    def add(self, position, normal, joints=(0, 0, 0, 0), weights=(1.0, 0.0, 0.0, 0.0)):
        self.vertices.append((position, normal, joints, weights))
        return len(self.vertices) - 1


def sheet(part, rows, columns, point, normal, flip, joints=(0, 0, 0, 0)):
    """A rows x columns grid of quads over point(u, v), u and v in 0..1; [flip] turns the faces to the other side."""
    base = len(part.vertices)
    for r in range(rows + 1):
        for c in range(columns + 1):
            part.add(point(c / columns, r / rows), normal, joints)
    for r in range(rows):
        for c in range(columns):
            a = base + r * (columns + 1) + c
            b, d, e = a + 1, a + columns + 1, a + columns + 2
            for tri in ((a, d, b), (b, d, e)):
                part.triangles.append(tri[::-1] if flip else tri)


def lathe(part, profile, sectors=16):
    """Turns (x, radius) points around the X axis."""
    base = len(part.vertices)
    for i, (x, radius) in enumerate(profile):
        x0, r0 = profile[max(i - 1, 0)]
        x1, r1 = profile[min(i + 1, len(profile) - 1)]
        length = math.hypot(x1 - x0, r1 - r0)
        for k in range(sectors + 1):
            angle = 2 * math.pi * k / sectors
            around, along = (x1 - x0) / length, (r0 - r1) / length
            part.add([x, radius * math.cos(angle), radius * math.sin(angle)],
                     [along, around * math.cos(angle), around * math.sin(angle)])
    for i in range(len(profile) - 1):
        for k in range(sectors):
            a = base + i * (sectors + 1) + k
            d = a + sectors + 1
            part.triangles += [(a, a + 1, d), (a + 1, d + 1, d)]


def write_glb(path, parts, nodes, scenes, joints, inverse_binds):
    blob, views, accessors = bytearray(), [], []

    def put(values, fmt, kind, component, target=None, minmax=False):
        blob.extend(b"\0" * (-len(blob) % 4))
        offset = len(blob)
        for v in values:
            blob.extend(struct.pack("<" + fmt * len(v), *v))
        view = {"buffer": 0, "byteOffset": offset, "byteLength": len(blob) - offset}
        if target:
            view["target"] = target
        views.append(view)
        acc = {"bufferView": len(views) - 1, "componentType": component, "count": len(values), "type": kind}
        if minmax:
            rounded = [struct.unpack("<3f", struct.pack("<3f", *v)) for v in values]
            acc["min"] = [min(v[k] for v in rounded) for k in range(3)]
            acc["max"] = [max(v[k] for v in rounded) for k in range(3)]
        accessors.append(acc)
        return len(accessors) - 1

    primitives, materials = [], []
    for part in parts:
        columns = list(zip(*part.vertices))
        primitives.append({
            "attributes": {
                "POSITION": put(columns[0], "f", "VEC3", 5126, 34962, minmax=True),
                "NORMAL": put(columns[1], "f", "VEC3", 5126, 34962),
                "JOINTS_0": put(columns[2], "H", "VEC4", 5123, 34962),
                "WEIGHTS_0": put(columns[3], "f", "VEC4", 5126, 34962),
            },
            "indices": put([[i] for t in part.triangles for i in t], "I", "SCALAR", 5125, 34963),
            "material": len(materials),
        })
        materials.append({"name": part.name, "pbrMetallicRoughness": {
            "baseColorFactor": srgb_to_linear(part.color), "metallicFactor": 0.0, "roughnessFactor": part.roughness}})
    name = os.path.basename(path).rsplit(".", 1)[0]
    binds = put(inverse_binds, "f", "MAT4", 5126)
    doc = {
        "asset": {"version": "2.0", "generator": "skate tools/scripts/showcase_cloth.py"},
        "scene": 0, "scenes": scenes, "nodes": nodes,
        "skins": [{"joints": joints, "inverseBindMatrices": binds, "name": name + "Skin"}],
        "meshes": [{"name": name, "primitives": primitives}],
        "materials": materials, "accessors": accessors, "bufferViews": views,
        "buffers": [{"byteLength": len(blob)}],
    }
    text = json.dumps(doc, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    blob += b"\0" * (-len(blob) % 4)
    total = 12 + 8 + len(text) + 8 + len(blob)
    with open(path, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, total))
        f.write(struct.pack("<II", len(text), 0x4E4F534A) + text)
        f.write(struct.pack("<II", len(blob), 0x004E4942) + bytes(blob))
    print(f"{path}: {sum(len(p.vertices) for p in parts)} vertices, "
          f"{sum(len(p.triangles) for p in parts)} triangles, {total} bytes")


def between(a, b, t):
    """The vertex at t from a to b, with its four strongest bone weights."""
    def mix(p, q):
        return [x + (y - x) * t for x, y in zip(p, q)]
    bones = {}
    for (_, _, joints, weights), share in ((a, 1 - t), (b, t)):
        for joint, weight in zip(joints, weights):
            bones[joint] = bones.get(joint, 0.0) + weight * share
    top = sorted(bones.items(), key=lambda item: -item[1])[:4]
    top += [(0, 0.0)] * (4 - len(top))
    total = sum(weight for _, weight in top)
    return mix(a[0], b[0]), mix(a[1], b[1]), [j for j, _ in top], [w / total for _, w in top]


def mantle(part, doc, data, start):
    mesh = next(m for m in doc["meshes"] if m["name"] == "torso")["primitives"][0]
    attr = mesh["attributes"]
    source = list(zip(*(accessor(doc, data, start, attr[k]) for k in ("POSITION", "NORMAL", "JOINTS_0", "WEIGHTS_0"))))
    index = [i[0] for i in accessor(doc, data, start, mesh["indices"])]
    kept = {}

    def keep(vertex):
        position, normal, joints, weights = vertex
        key = tuple(round(x, 5) for x in (*position, *normal))
        if key not in kept:
            out = [p + n * MANTLE_INFLATE for p, n in zip(position, normal)]
            kept[key] = part.add(out, normal, joints, weights)
        return kept[key]

    for t in range(0, len(index), 3):
        corners = [source[i] for i in index[t:t + 3]]
        polygon = []
        for a, b in zip(corners, corners[1:] + corners[:1]):
            above_a, above_b = a[0][1] >= MANTLE_Y, b[0][1] >= MANTLE_Y
            if above_a:
                polygon.append(a)
            if above_a != above_b:
                polygon.append(between(a, b, (MANTLE_Y - a[0][1]) / (b[0][1] - a[0][1])))
        ids = [keep(v) for v in polygon]
        part.triangles += [(ids[0], ids[i], ids[i + 1]) for i in range(1, len(ids) - 1)]


def cape_point(u, v):
    """Tucked under the mantle at the top, clear of the back below it, its sides closer to the body than its middle."""
    side = 2 * u - 1
    half = SHEET_HALF_TOP + (SHEET_HALF_BOTTOM - SHEET_HALF_TOP) * v
    y = SHEET_TOP + (SHEET_BOTTOM - SHEET_TOP) * v
    tucked = min(1.0, max(0.0, (SHEET_TOP - y) / 0.1))
    return [side * half, y, -0.17 - 0.035 * tucked + 0.05 * side * side]


def write_cape(james, out):
    doc, data, start = read_glb(james)
    skin = doc["skins"][0]
    names = [doc["nodes"][n]["name"] for n in skin["joints"]]
    spine = next(i for i, name in enumerate(names) if name.endswith("_Spine2"))
    cape, lining = Part("cape", CAPE_COLOR), Part("lining", LINING_COLOR)
    mantle(cape, doc, data, start)
    joints = (spine, 0, 0, 0)
    sheet(cape, 24, 14, cape_point, [0, 0, -1], True, joints)
    sheet(lining, 24, 14, cape_point, [0, 0, 1], False, joints)
    torso = next(i for i, m in enumerate(doc["meshes"]) if m["name"] == "torso")
    nodes = []
    for node in doc["nodes"]:
        plain = {k: v for k, v in node.items() if k not in ("mesh", "skin")}
        if node.get("mesh") == torso:
            plain.update(name="Cape", mesh=0, skin=0)
        nodes.append(plain)
    binds = accessor(doc, data, start, skin["inverseBindMatrices"])
    write_glb(out, [cape, lining], nodes, doc["scenes"], skin["joints"], binds)


def write_on_pole(out, parts):
    name = os.path.basename(out).rsplit(".", 1)[0]
    nodes = [{"name": name + "Root", "children": [1, 2]}, {"name": "Pole"}, {"name": name, "mesh": 0, "skin": 0}]
    write_glb(out, parts, nodes, [{"nodes": [0]}], [1], [IDENTITY])


def flag_parts():
    field, band = Part("flag", FLAG_COLOR), Part("band", BAND_COLOR)
    third = (FLAG_TO - FLAG_FROM) / 3
    for i, part in enumerate((field, band, field)):
        x = FLAG_FROM + i * third

        def point(u, v, x=x):
            return [x + u * third, -v * FLAG_LENGTH, 0.0]
        sheet(part, 32, 5, point, [0, 0, 1], False)
        sheet(part, 32, 5, point, [0, 0, -1], True)
    return [field, band]


def pole_parts():
    pole, knob = Part("pole", POLE_COLOR, 0.35), Part("knob", KNOB_COLOR, 0.3)
    lathe(pole, [(0.0, POLE_RADIUS), (POLE_LENGTH, POLE_RADIUS)])
    steps = 10
    lathe(knob, [(POLE_LENGTH + KNOB_RADIUS * (0.8 - math.cos(math.pi * i / steps)),
                  max(KNOB_RADIUS * math.sin(math.pi * i / steps), 1e-4)) for i in range(steps + 1)])
    return [pole, knob]


def main():
    james, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    write_cape(james, os.path.join(out, "ShowcaseCape.glb"))
    write_on_pole(os.path.join(out, "ShowcaseFlag.glb"), flag_parts())
    write_on_pole(os.path.join(out, "ShowcaseFlagPole.glb"), pole_parts())


if __name__ == "__main__":
    main()
