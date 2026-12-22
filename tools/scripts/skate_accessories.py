#!/usr/bin/env python3
"""Builds the skater's rigid accessories, original shapes made from formulas with no third-party or James geometry in
them (GPL-117): assets/Models/skate_cap.glb (item skate.hat), a six-panel cap, and assets/Models/skate_glasses.glb
(item skate.glasses), sunglasses.

Metres, Y up, face toward +Z. The origin of each is its humanoid socket (`head`: 0.17 m above and 0.02 m ahead of the
head bone, `eyes`: 0.09 m and 0.10 m), so the items need no offset. The cap is sized to cover the open top of James's
head and the glasses to clear his face. Plain materials, no texture.

Usage: python3 -I tools/scripts/skate_accessories.py assets/Models   (standard library only)
"""
import json
import math
import struct
import sys

BASE_Y = -0.071
HEIGHT = 0.112
CENTER_Z = 0.003
SIDE, FRONT, BACK = 0.094, 0.119, 0.097
ROUNDNESS = 2.5
AROUND = 96
UP = 16
SHELL = 0.003
BRIM_HALF_ANGLE = math.radians(56)
BRIM_LENGTH = 0.064
BRIM_THICKNESS = 0.0035
BRIM_STEPS = 32
CAP_MATERIALS = (("cap", (0.07, 0.42, 0.40), 0.8), ("cap_brim", (0.93, 0.68, 0.16), 0.8))

LENS_X, LENS_Y = 0.034, -0.001
LENS_WIDTH, LENS_HEIGHT = 0.025, 0.017
FRAME = 0.0035
FACE_Z, WRAP = 0.0435, 5.5
HINGE_X, EAR_X, EAR_Z = 0.066, 0.084, -0.08
GLASSES_MATERIALS = (("glasses_frame", (0.92, 0.92, 0.9), 0.4), ("glasses_lens", (0.1, 0.62, 0.85), 0.15))


def radius(angle):
    depth = FRONT if math.cos(angle) > 0 else BACK
    s, c = abs(math.sin(angle)) / SIDE, abs(math.cos(angle)) / depth
    seam = min(abs((angle - k * math.pi / 3 + math.pi) % (2 * math.pi) - math.pi) for k in range(6))
    return (s ** ROUNDNESS + c ** ROUNDNESS) ** (-1 / ROUNDNESS) * (1 - 0.012 * math.exp(-(seam / 0.035) ** 2))


def crown_point(angle, t, inset):
    r = (radius(angle) - inset) * (1 - t ** 2.6) ** (1 / 2.6)
    return r * math.sin(angle), BASE_Y + (HEIGHT - inset) * t, CENTER_Z + r * math.cos(angle)


def crown(inset):
    ts = [math.sin(math.pi / 2 * i / UP) for i in range(UP + 1)]
    return [[crown_point(2 * math.pi * a / AROUND, t, inset) for a in range(AROUND + 1)] for t in ts]


def brim(lift):
    rows = []
    for step in range(9):
        out = step / 8
        row = []
        for i in range(BRIM_STEPS + 1):
            angle = BRIM_HALF_ANGLE * (2 * i / BRIM_STEPS - 1)
            reach = BRIM_LENGTH * max(0.0, math.cos(angle / BRIM_HALF_ANGLE * math.pi / 2)) ** 0.45
            r = radius(angle) - SHELL + reach * out
            x = r * math.sin(angle)
            row.append((x, BASE_Y + 0.004 + lift - 0.9 * x * x + 0.05 * reach * out, CENTER_Z + r * math.cos(angle)))
        rows.append(row)
    return rows


def button():
    top = BASE_Y + HEIGHT
    return [[(0.008 * math.cos(b) * math.sin(a), top - 0.001 + 0.004 * math.sin(b), CENTER_Z + 0.008 * math.cos(b) * math.cos(a))
             for a in (2 * math.pi * i / 16 for i in range(17))] for b in (math.pi / 2 * k / 4 for k in range(5))]


class Mesh:
    def __init__(self):
        self.positions, self.normals, self.uvs, self.indices = [], [], [], []

    def grid(self, rows, flip=False):
        """Rows go up or outward and columns counter-clockwise from above; flip turns the surface inside out."""
        height, width = len(rows), len(rows[0])
        base = len(self.positions)
        points = [p for row in rows for p in row]
        sums = {}
        key = lambda p: tuple(round(c, 6) for c in p)
        for j in range(height - 1):
            for i in range(width - 1):
                a, b, c, d = j * width + i, j * width + i + 1, (j + 1) * width + i + 1, (j + 1) * width + i
                for tri in ((a, b, c), (a, c, d)):
                    if flip:
                        tri = tri[::-1]
                    p, q, r = (points[k] for k in tri)
                    u, v = [q[k] - p[k] for k in range(3)], [r[k] - p[k] for k in range(3)]
                    n = (u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
                    if sum(x * x for x in n) < 1e-18:
                        continue
                    self.indices += [base + k for k in tri]
                    for k in tri:
                        total = sums.setdefault(key(points[k]), [0.0, 0.0, 0.0])
                        for axis in range(3):
                            total[axis] += n[axis]
        for index, p in enumerate(points):
            n = sums.get(key(p), [0.0, 1.0, 0.0])
            length = math.sqrt(sum(x * x for x in n)) or 1.0
            self.positions.append(p)
            self.normals.append([x / length for x in n])
            self.uvs.append((index % width / (width - 1), index // width / (height - 1)))


def build_cap():
    outer, inner = crown(0.0), crown(SHELL)
    cap = Mesh()
    cap.grid(outer)
    cap.grid(inner, flip=True)
    cap.grid([inner[0], outer[0]])
    top, bottom = brim(BRIM_THICKNESS), brim(0.0)
    visor = Mesh()
    visor.grid(top, flip=True)
    visor.grid(bottom)
    visor.grid([bottom[-1], top[-1]])
    visor.grid(button())
    return cap, visor


def face(x):
    return FACE_Z - WRAP * x * x


def lens(side, grow, depth):
    """Rings from the centre of a lens to its rounded edge, following the wrap of the frame."""
    rows = []
    for ring in range(6):
        row = []
        for i in range(33):
            angle = 2 * math.pi * i / 32
            c, s = math.cos(angle), math.sin(angle)
            r = ring / 5 * (abs(c) ** 3 + abs(s) ** 3) ** (-1 / 3)
            x = side * LENS_X + r * c * (LENS_WIDTH + grow)
            row.append((x, LENS_Y + r * s * (LENS_HEIGHT + grow), face(x) + depth))
        rows.append(row)
    return rows


def bar(mesh, start, end, half_height, half_width):
    """A box between two points in the horizontal plane."""
    along = [end[k] - start[k] for k in range(3)]
    length = math.hypot(along[0], along[2])
    sx, sz = along[2] / length * half_width, -along[0] / length * half_width
    corners = [(sx, sz, -half_height), (sx, sz, half_height), (-sx, -sz, half_height), (-sx, -sz, -half_height)]
    ends = [[(p[0] + x, p[1] + y, p[2] + z) for x, z, y in corners] for p in (start, end)]
    for i in range(4):
        j = (i + 1) % 4
        mesh.grid([[ends[0][i], ends[0][j]], [ends[1][i], ends[1][j]]])
    mesh.grid([[ends[0][1], ends[0][0]], [ends[0][2], ends[0][3]]])
    mesh.grid([[ends[1][0], ends[1][1]], [ends[1][3], ends[1][2]]])


def build_glasses():
    frame, glass = Mesh(), Mesh()
    for side in (-1, 1):
        glass.grid(lens(side, 0.0, 0.0), flip=True)
        front, back = lens(side, FRAME, -0.0012), lens(side, FRAME, -0.004)
        frame.grid(front, flip=True)
        frame.grid(back)
        frame.grid([front[-1], back[-1]], flip=True)
        bar(frame, (side * HINGE_X, LENS_Y + 0.008, face(HINGE_X) - 0.002), (side * EAR_X, LENS_Y + 0.008, EAR_Z), 0.003, 0.0012)
        bar(frame, (side * (LENS_X + LENS_WIDTH), LENS_Y + 0.008, face(LENS_X + LENS_WIDTH) - 0.0025),
            (side * (HINGE_X + 0.001), LENS_Y + 0.008, face(HINGE_X) - 0.0025), 0.003, 0.0014)
    bar(frame, (-0.012, LENS_Y + 0.008, face(0.012) - 0.0025), (0.012, LENS_Y + 0.008, face(0.012) - 0.0025), 0.0022, 0.0015)
    return frame, glass


def srgb_to_linear(c):
    return round(c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4, 4)


def write(out, name, parts, materials):
    blob, views, accessors, primitives = bytearray(), [], [], []

    def add(rows, kind, fmt, ctype, target):
        data = b"".join(struct.pack("<%d%s" % (len(r), fmt), *r) for r in rows)
        views.append({"buffer": 0, "byteOffset": len(blob), "byteLength": len(data), "target": target})
        blob.extend(data)
        acc = {"bufferView": len(views) - 1, "componentType": ctype, "count": len(rows), "type": kind}
        if kind == "VEC3":
            acc["min"] = [min(r[k] for r in rows) for k in range(3)]
            acc["max"] = [max(r[k] for r in rows) for k in range(3)]
        accessors.append(acc)
        return len(accessors) - 1

    for material, part in enumerate(parts):
        rows = [struct.unpack("<3f", struct.pack("<3f", *p)) for p in part.positions]
        primitives.append({"attributes": {
            "POSITION": add(rows, "VEC3", "f", 5126, 34962), "NORMAL": add(part.normals, "VEC3", "f", 5126, 34962),
            "TEXCOORD_0": add(part.uvs, "VEC2", "f", 5126, 34962),
        }, "indices": add([(i,) for i in part.indices], "SCALAR", "I", 5125, 34963), "material": material})
    doc = {
        "asset": {"version": "2.0", "generator": "skate tools/scripts/skate_accessories.py"},
        "scene": 0, "scenes": [{"nodes": [0]}], "nodes": [{"name": name, "mesh": 0}],
        "meshes": [{"name": name, "primitives": primitives}],
        "materials": [{"name": material, "pbrMetallicRoughness": {
            "baseColorFactor": [srgb_to_linear(c) for c in color] + [1.0], "metallicFactor": 0.0, "roughnessFactor": roughness,
        }} for material, color, roughness in materials],
        "accessors": accessors, "bufferViews": views, "buffers": [{"byteLength": len(blob)}],
    }
    text = json.dumps(doc, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    with open(out, "wb") as f:
        f.write(struct.pack("<III", 0x46546C67, 2, 28 + len(text) + len(blob)))
        f.write(struct.pack("<II", len(text), 0x4E4F534A) + text)
        f.write(struct.pack("<II", len(blob), 0x004E4942) + bytes(blob))
    print("%s: %d triangles" % (out, sum(len(p.indices) for p in parts) // 3))


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    write(sys.argv[1] + "/skate_cap.glb", "cap", build_cap(), CAP_MATERIALS)
    write(sys.argv[1] + "/skate_glasses.glb", "glasses", build_glasses(), GLASSES_MATERIALS)
