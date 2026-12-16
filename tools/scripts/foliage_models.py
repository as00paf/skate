#!/usr/bin/env python3
"""
Generates the engine's bundled foliage models (AST-65, REN-29 §10): two low-poly trees with two LODs each and a bush,
written as binary glTF to assets/Models/Foliage/. They are made here, from code, and dedicated to the public domain
(CC0 1.0, see assets/Models/Foliage/LICENSE.txt). Run it again after changing a shape:

    python3 -I tools/scripts/foliage_models.py assets/Models/Foliage

Every vertex carries the TREE wind convention in COLOR_0 (REN-29 §5.2): r = branch weight, g = leaf flutter weight,
b = phase offset (0..1), a = 1. Trunks have no branch or flutter weight; canopies get more branch weight the higher
they are and full flutter, with one phase per leaf clump. Faces are flat shaded. Each model has two primitives with
their own material: `Bark` and `Leaves` (the bush has only `Leaves`). The output is deterministic.
"""
import json
import math
import os
import random
import struct
import sys

BARK = (0.32, 0.22, 0.13, 1.0)
LEAVES = (0.23, 0.47, 0.16, 1.0)
PINE = (0.13, 0.33, 0.17, 1.0)
BUSH = (0.27, 0.45, 0.18, 1.0)


def srgb_to_linear(color):
    """glTF colour factors are linear; the colours above are authored in sRGB, as Material holds them."""
    def lin(c):
        return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4
    return [round(lin(c), 4) for c in color[:3]] + [color[3]]


class Part:
    """Flat-shaded triangles of one material."""

    def __init__(self, name, color):
        self.name, self.color = name, color
        self.positions, self.normals, self.colors = [], [], []

    def tri(self, a, b, c, weights):
        n = normalize(cross(sub(b, a), sub(c, a)))
        for p in (a, b, c):
            self.positions.append(p)
            self.normals.append(n)
            self.colors.append(weights(p))


def sub(a, b): return (a[0] - b[0], a[1] - b[1], a[2] - b[2])
def cross(a, b): return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def normalize(v):
    length = math.sqrt(v[0] ** 2 + v[1] ** 2 + v[2] ** 2) or 1.0
    return (v[0] / length, v[1] / length, v[2] / length)


def trunk(part, height, r0, r1, sides):
    """A tapered prism from y=0 to [height], no caps (hidden in the canopy and the ground)."""
    ring = lambda y, r: [(r * math.cos(2 * math.pi * i / sides), y, r * math.sin(2 * math.pi * i / sides)) for i in range(sides)]
    low, high = ring(0.0, r0), ring(height, r1)
    still = lambda p: (0.0, 0.0, 0.0, 1.0)
    for i in range(sides):
        j = (i + 1) % sides
        part.tri(low[i], high[j], low[j], still)
        part.tri(low[i], high[i], high[j], still)


def icosphere(subdivisions):
    t = (1 + math.sqrt(5)) / 2
    verts = [normalize(v) for v in [(-1, t, 0), (1, t, 0), (-1, -t, 0), (1, -t, 0), (0, -1, t), (0, 1, t), (0, -1, -t),
                                    (0, 1, -t), (t, 0, -1), (t, 0, 1), (-t, 0, -1), (-t, 0, 1)]]
    faces = [(0, 11, 5), (0, 5, 1), (0, 1, 7), (0, 7, 10), (0, 10, 11), (1, 5, 9), (5, 11, 4), (11, 10, 2), (10, 7, 6),
             (7, 1, 8), (3, 9, 4), (3, 4, 2), (3, 2, 6), (3, 6, 8), (3, 8, 9), (4, 9, 5), (2, 4, 11), (6, 2, 10),
             (8, 6, 7), (9, 8, 1)]
    for _ in range(subdivisions):
        cache, out = {}, []

        def mid(a, b):
            key = (min(a, b), max(a, b))
            if key not in cache:
                verts.append(normalize(tuple((verts[a][k] + verts[b][k]) / 2 for k in range(3))))
                cache[key] = len(verts) - 1
            return cache[key]
        for a, b, c in faces:
            ab, bc, ca = mid(a, b), mid(b, c), mid(c, a)
            out += [(a, ab, ca), (b, bc, ab), (c, ca, bc), (ab, bc, ca)]
        faces = out
    return verts, faces


def clump(part, center, radius, squash, subdivisions, phase, rng, top, base):
    """A jittered, squashed sphere of leaves; branch weight grows with height between [base] and [top]."""
    verts, faces = icosphere(subdivisions)
    moved = []
    for v in verts:
        k = 1.0 + rng.uniform(-0.12, 0.12)
        moved.append((center[0] + v[0] * radius * k, center[1] + v[1] * radius * squash * k, center[2] + v[2] * radius * k))

    def weights(p):
        h = min(max((p[1] - base) / max(top - base, 1e-3), 0.0), 1.0)
        return (round(0.3 + 0.6 * h, 4), 1.0, phase, 1.0)
    for a, b, c in faces:
        part.tri(moved[a], moved[b], moved[c], weights)


def cone(part, y0, height, radius, sides, phase, top, base):
    tip = (0.0, y0 + height, 0.0)
    ring = [(radius * math.cos(2 * math.pi * i / sides), y0, radius * math.sin(2 * math.pi * i / sides)) for i in range(sides)]
    center = (0.0, y0, 0.0)

    def weights(p):
        h = min(max((p[1] - base) / max(top - base, 1e-3), 0.0), 1.0)
        return (round(0.2 + 0.6 * h, 4), 0.6, phase, 1.0)
    for i in range(sides):
        j = (i + 1) % sides
        part.tri(ring[i], tip, ring[j], weights)
        part.tri(ring[j], center, ring[i], weights)


def round_tree(lod):
    rng = random.Random(11)
    bark, leaves = Part("Bark", BARK), Part("Leaves", LEAVES)
    trunk(bark, 2.4, 0.17, 0.11, 8 if lod == 0 else 5)
    if lod == 0:
        for i, (c, r) in enumerate([((0.0, 3.1, 0.0), 1.25), ((0.55, 2.7, 0.35), 0.85), ((-0.5, 2.8, -0.3), 0.9)]):
            clump(leaves, c, r, 0.85, 1, round(i / 3, 4), rng, top=4.2, base=2.0)
    else:
        clump(leaves, (0.0, 3.0, 0.0), 1.45, 0.85, 0, 0.0, rng, top=4.2, base=2.0)
    return [bark, leaves]


def pine_tree(lod):
    bark, leaves = Part("Bark", BARK), Part("Leaves", PINE)
    trunk(bark, 1.6, 0.15, 0.08, 7 if lod == 0 else 5)
    tiers = [(1.0, 2.0, 1.3), (2.2, 1.8, 1.0), (3.3, 1.6, 0.7)] if lod == 0 else [(1.0, 2.6, 1.3), (2.6, 2.3, 0.85)]
    for i, (y, h, r) in enumerate(tiers):
        cone(leaves, y, h, r, 8 if lod == 0 else 5, round(i / len(tiers), 4), top=5.0, base=1.0)
    return [bark, leaves]


def bush():
    rng = random.Random(23)
    leaves = Part("Leaves", BUSH)
    for i, (c, r) in enumerate([((0.0, 0.45, 0.0), 0.6), ((0.4, 0.35, 0.2), 0.42), ((-0.35, 0.35, -0.25), 0.45)]):
        clump(leaves, c, r, 0.8, 1, round(i / 3, 4), rng, top=1.0, base=0.0)
    return [leaves]


def glb(name, parts):
    """Binary glTF 2.0 with one node and mesh, one primitive per part: POSITION, NORMAL, COLOR_0 and indices."""
    bin_data, views, accessors, primitives = bytearray(), [], [], []

    def view(data, target):
        while len(bin_data) % 4:
            bin_data.append(0)
        views.append({"buffer": 0, "byteOffset": len(bin_data), "byteLength": len(data), "target": target})
        bin_data.extend(data)
        return len(views) - 1

    def floats(rows, kind, bounds):
        flat = [x for row in rows for x in row]
        v = view(struct.pack("<%df" % len(flat), *flat), 34962)
        acc = {"bufferView": v, "componentType": 5126, "count": len(rows), "type": kind}
        if bounds:
            acc["min"] = [min(r[k] for r in rows) for k in range(len(rows[0]))]
            acc["max"] = [max(r[k] for r in rows) for k in range(len(rows[0]))]
        accessors.append(acc)
        return len(accessors) - 1

    for m, part in enumerate(parts):
        count = len(part.positions)
        pos = floats(part.positions, "VEC3", True)
        nor = floats(part.normals, "VEC3", False)
        col = floats(part.colors, "VEC4", False)
        iv = view(struct.pack("<%dI" % count, *range(count)), 34963)
        accessors.append({"bufferView": iv, "componentType": 5125, "count": count, "type": "SCALAR"})
        primitives.append({"attributes": {"POSITION": pos, "NORMAL": nor, "COLOR_0": col}, "indices": len(accessors) - 1,
                           "material": m, "mode": 4})
    while len(bin_data) % 4:
        bin_data.append(0)
    doc = {
        "asset": {"version": "2.0", "generator": "Skate foliage_models.py", "copyright": "CC0 1.0"},
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": name, "mesh": 0}],
        "meshes": [{"name": name, "primitives": primitives}],
        "materials": [{"name": p.name, "doubleSided": False,
                       "pbrMetallicRoughness": {"baseColorFactor": srgb_to_linear(p.color), "metallicFactor": 0.0, "roughnessFactor": 0.9}}
                      for p in parts],
        "accessors": accessors, "bufferViews": views, "buffers": [{"byteLength": len(bin_data)}],
    }
    text = json.dumps(doc, separators=(",", ":")).encode("utf-8")
    text += b" " * (-len(text) % 4)
    total = 12 + 8 + len(text) + 8 + len(bin_data)
    return (struct.pack("<III", 0x46546C67, 2, total) + struct.pack("<II", len(text), 0x4E4F534A) + text
            + struct.pack("<II", len(bin_data), 0x004E4942) + bytes(bin_data))


MODELS = {
    "tree_round_lod0.glb": lambda: round_tree(0),
    "tree_round_lod1.glb": lambda: round_tree(1),
    "tree_pine_lod0.glb": lambda: pine_tree(0),
    "tree_pine_lod1.glb": lambda: pine_tree(1),
    "bush.glb": bush,
}


def main(out_dir):
    os.makedirs(out_dir, exist_ok=True)
    for file, build in MODELS.items():
        parts = build()
        with open(os.path.join(out_dir, file), "wb") as f:
            f.write(glb(file[:-4], parts))
        print(file, sum(len(p.positions) // 3 for p in parts), "triangles")


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "assets/Models/Foliage")
