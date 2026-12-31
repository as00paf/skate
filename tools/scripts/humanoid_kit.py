"""Shapes, skin weights and the glTF file of the default humanoid (AST-130), for humanoid_looks.py beside it.

Usage: imported by humanoid_looks.py, not run alone. Needs Blender 5, whose python brings bpy, bmesh, numpy and openvdb.

Metres, in the engine's own axes: +Y up, facing +Z, the left side at +X. A shape is a function giving the distance to its surface, below 0 inside.
humanoid_rig.json holds the 65 bones [name, parent, translation, rotation] at rest; every clip of the engine is made for these names and this pose."""
import json
import os
import struct

import bmesh
import bpy
import numpy as np
import openvdb

with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "humanoid_rig.json")) as _f:
    RIG = json.load(_f)
_PREFIX = RIG[0][0][: -len("Hips")]
NAMES = [r[0][len(_PREFIX):] for r in RIG]


def _local(t, q):
    x, y, z, w = q
    m = np.eye(4)
    m[:3, :3] = [[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                 [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                 [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]]
    m[:3, 3] = t
    return m


BIND = []
for _name, _parent, _t, _q in RIG:
    BIND.append((BIND[_parent] if _parent >= 0 else np.eye(4)) @ _local(_t, _q))
J = {n: m[:3, 3] for n, m in zip(NAMES, BIND)}


# ---- Shapes ------------------------------------------------------------------------------------------------------------------------------
def ball(p, at, r):
    r = np.broadcast_to(np.array(r, float), 3)
    q = (p - np.array(at, float)) / r
    k = np.linalg.norm(q, axis=-1)
    return (k - 1) * k / np.maximum(np.linalg.norm(q / r, axis=-1), 1e-6)


def rope(p, points, flat=(1, 1, 1)):
    """A round tube through ((x, y, z), radius) points; flat stretches it along the axes."""
    f, best = np.array(flat, float), None
    q = p / f
    for (a, ra), (b, rb) in zip(points, points[1:]):
        a, b = np.array(a, float) / f, np.array(b, float) / f
        d = b - a
        t = np.clip(((q - a) @ d) / max(d @ d, 1e-9), 0, 1)
        new = np.linalg.norm(q - a - t[..., None] * d, axis=-1) - (ra + (rb - ra) * t)
        best = new if best is None else np.minimum(best, new)
    return best * f.min()


def box(p, at, half, r=.01):
    q = np.abs(p - np.array(at, float)) - (np.array(half, float) - r)
    return np.linalg.norm(np.maximum(q, 0), axis=-1) + np.minimum(q.max(axis=-1), 0) - r


def stack(p, rings, power=2.3):
    """Rings one above the other: (y, half width, front, back, middle z). A power over 2 makes them squarer."""
    y, r = p[..., 1], np.array(rings, float)
    fine = np.linspace(r[0, 0], r[-1, 0], 200)
    w, f, b, m = (np.interp(y, fine, np.convolve(np.pad(np.interp(fine, r[:, 0], r[:, i]), 12, "edge"), np.ones(25) / 25, "valid")) for i in (1, 2, 3, 4))
    z = p[..., 2] - m
    d = np.where(z > 0, f, b)
    k = (np.abs(p[..., 0] / w) ** power + np.abs(z / d) ** power) ** (1 / power)
    return np.maximum((k - 1) * np.minimum(w, d), np.maximum(r[0, 0] - y, y - r[-1, 0]))


def torus(p, at, wide, deep, r, tilt=0.0):
    """A ring lying flat about at, tilted by degrees about x (above 0: the front goes down)."""
    a, q = np.radians(tilt), p - np.array(at, float)
    y, z = q[..., 1] * np.cos(a) + q[..., 2] * np.sin(a), q[..., 2] * np.cos(a) - q[..., 1] * np.sin(a)
    k = np.hypot(q[..., 0] / wide, z / deep)
    return np.hypot((k - 1) * min(wide, deep), y) - r


def blend(k, *shapes):
    out = shapes[0]
    for s in shapes[1:]:
        h = np.maximum(k - np.abs(out - s), 0) / k
        out = np.minimum(out, s) - h * h * k / 4
    return out


def carve(k, shape, tool):
    return -blend(k, -shape, tool)


def slope(f, p, e=.0006):
    k = np.array([(1, 1, 1), (1, -1, -1), (-1, 1, -1), (-1, -1, 1)], float)
    g = sum(f(p + v * e)[..., None] * v for v in k)
    return g / np.maximum(np.linalg.norm(g, axis=-1, keepdims=True), 1e-12)


# ---- Skin --------------------------------------------------------------------------------------------------------------------------------
def _ends(bone):
    """The segments a bone moves: from its joint to each joint after it."""
    i = NAMES.index(bone)
    ends = [BIND[k][:3, 3] for k, r in enumerate(RIG) if r[1] == i]
    if bone in ("Hips", "Spine2"):                       # not out to the thighs and shoulders
        ends = [J["Spine" if bone == "Hips" else "Neck"]]
    return [(BIND[i][:3, 3], e) for e in ends] or [(BIND[i][:3, 3],) * 2]


def weights(v, bones, soft):
    """The four nearest bones, shared over about `soft` metres where two are equally near."""
    d = np.full((len(v), len(bones)), 9.0)
    for i, bone in enumerate(bones):
        for a, b in _ends(bone):
            w = b - a
            t = np.clip(((v - a) @ w) / max(w @ w, 1e-9), 0, 1)
            d[:, i] = np.minimum(d[:, i], np.linalg.norm(v - a - t[:, None] * w, axis=1))
    w = np.exp(-(d - d.min(axis=1, keepdims=True)) / soft)
    order = np.argsort(-w, axis=1)[:, :4]
    top = np.take_along_axis(w, order, 1)
    top[top < .02] = 0
    top /= top.sum(axis=1, keepdims=True)
    ids = np.array([NAMES.index(b) for b in bones])[order]
    ids[top == 0] = 0
    pad = 4 - ids.shape[1]
    return np.pad(ids, ((0, 0), (0, pad))), np.pad(top, ((0, 0), (0, pad)))


# ---- A model -----------------------------------------------------------------------------------------------------------------------------
def colour(hexa):
    c = np.array([int(hexa[i:i + 2], 16) / 255 for i in (0, 2, 4)])
    return [round(float(x), 5) for x in np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4)]


class Model:
    def __init__(self, name, looks):
        """looks: {material: (hex colour, roughness, metallic[, glow])}."""
        self.name, self.looks, self.groups, self.pieces = name, looks, {}, []

    def piece(self, f, low, high, step, triangles, bones, part, look, soft=.011, cuts=()):
        """A closed surface. part and look: a name, or a function of the triangles' middles giving names; cuts: (axis, place) planes where these change, so
        that the borders are straight."""
        low, high = np.array(low, float), np.array(high, float)
        n = np.ceil((high - low) / step).astype(int) + 1
        grid = np.stack(np.meshgrid(*[low[i] + step * np.arange(n[i]) for i in range(3)], indexing="ij"), -1)
        vdb = openvdb.FloatGrid(background=1.0)
        vdb.copyFromArray(np.asarray(f(grid), dtype=np.float32))
        points, quads = vdb.convertToQuads(isovalue=0.0)
        bm = bmesh.new()
        vs = [bm.verts.new(q) for q in points * step + low]
        for q in quads:
            if len(set(q)) > 2:
                bm.faces.new([vs[i] for i in dict.fromkeys(q.tolist())])
        mesh = bpy.data.meshes.new("piece")
        bm.to_mesh(mesh)
        bm.free()
        ob = bpy.data.objects.new("piece", mesh)
        bpy.context.scene.collection.objects.link(ob)
        bpy.context.view_layer.objects.active = ob
        ob.select_set(True)
        thin = ob.modifiers.new("thin", "DECIMATE")
        thin.ratio = min(1.0, triangles / max(1, 2 * len(quads)))
        bpy.ops.object.modifier_apply(modifier="thin")
        bm = bmesh.new()
        bm.from_mesh(ob.data)
        bpy.data.objects.remove(ob)
        for axis, at in cuts:
            no = [0.0, 0.0, 0.0]
            no[axis] = 1.0
            bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], dist=1e-5, plane_co=[at * q for q in no], plane_no=no)
        bmesh.ops.triangulate(bm, faces=bm.faces)
        bm.verts.index_update()
        v = np.array([x.co for x in bm.verts], float)
        t = np.array([[x.index for x in q.verts] for q in bm.faces], int)
        bm.free()
        for _ in range(2):                                # thinning leaves points a little off the shape
            v = v - np.clip(f(v), -step, step)[:, None] * slope(f, v)
        a, b, c = (v[t[:, i]] for i in range(3))
        face = np.cross(b - a, c - a)
        middle = (a + b + c) / 3
        keep = np.linalg.norm(face, axis=1) > 1e-10
        t, face, middle = t[keep], face[keep], middle[keep]
        if (face * slope(f, middle)).sum() < 0:
            t = t[:, ::-1]
        ids, share = weights(v, bones, soft)
        corner = v[t]                                     # the normal is read a little inside the triangle: smooth on round places, sharp on edges
        normal = slope(f, corner + .12 * (middle[:, None] - corner))
        shared = np.zeros_like(v)                         # one normal a point, but on edges sharper than about 25 degrees
        np.add.at(shared, t, normal)
        shared /= np.maximum(np.linalg.norm(shared, axis=1, keepdims=True), 1e-9)
        normal = np.where(((normal * shared[t]).sum(-1) > .9)[..., None], shared[t], normal)
        named = lambda q: np.array([q] * len(t)) if isinstance(q, str) else np.array(q(middle))
        parts, looks = named(part), named(look)
        for key in sorted(set(zip(parts.tolist(), looks.tolist()))):
            m = (parts == key[0]) & (looks == key[1])
            self.groups.setdefault(key, []).append((corner[m].reshape(-1, 3), normal[m].reshape(-1, 3), ids[t[m]].reshape(-1, 4), share[t[m]].reshape(-1, 4)))
        self.pieces.append(len(t))

    def save(self, path):
        blob, views, accessors, meshes, count = bytearray(), [], [], [], 0

        def put(data, kind, code, target=None, bounds=False):
            while len(blob) % 4:
                blob.append(0)
            view = {"buffer": 0, "byteOffset": len(blob), "byteLength": data.nbytes}
            views.append(view | ({"target": target} if target else {}))
            blob.extend(data.tobytes())
            a = {"bufferView": len(views) - 1, "componentType": code, "count": len(data), "type": kind}
            if bounds:
                a |= {"min": data.min(axis=0).tolist(), "max": data.max(axis=0).tolist()}
            accessors.append(a)
            return len(accessors) - 1
        looks = list(self.looks)
        points = 0
        for (part, look), chunks in sorted(self.groups.items()):
            v, n, i, w = (np.concatenate([c[k] for c in chunks]) for k in range(4))
            key = np.concatenate([np.round(v * 1e5), np.round(n * 24)], axis=1).astype(np.int64)
            _, first, index = np.unique(key, axis=0, return_index=True, return_inverse=True)
            index = index.reshape(-1)
            at = {"POSITION": put(v[first].astype("<f4"), "VEC3", 5126, 34962, True), "NORMAL": put(n[first].astype("<f4"), "VEC3", 5126, 34962),
                  "TEXCOORD_0": put(np.full((len(first), 2), .5, "<f4"), "VEC2", 5126, 34962),
                  "JOINTS_0": put(i[first].astype("<u2"), "VEC4", 5123, 34962), "WEIGHTS_0": put(w[first].astype("<f4"), "VEC4", 5126, 34962)}
            meshes.append({"name": part, "primitives": [{"attributes": at, "indices": put(index.astype("<u4"), "SCALAR", 5125, 34963), "material": looks.index(look)}]})
            count, points = count + len(index) // 3, points + len(first)
        nodes = [{"name": r[0], "translation": r[2], "rotation": r[3]} for r in RIG]
        for i, r in enumerate(RIG):
            if r[1] >= 0:
                nodes[r[1]].setdefault("children", []).append(i)
        bodies = [{"name": f"{self.name}_{m['name']}_{i}", "mesh": i, "skin": 0} for i, m in enumerate(meshes)]
        inverse = np.array([np.linalg.inv(b).T for b in BIND], "<f4").reshape(-1, 16)
        materials = []
        for name, (hexa, rough, metal, *glow) in self.looks.items():
            m = {"name": f"{self.name}_{name}", "pbrMetallicRoughness": {"baseColorFactor": colour(hexa) + [1.0], "roughnessFactor": rough, "metallicFactor": metal}}
            materials.append(m | ({"emissiveFactor": colour(glow[0])} if glow else {}))
        doc = {"asset": {"version": "2.0", "generator": "tools/scripts/humanoid_looks.py"}, "scene": 0, "scenes": [{"nodes": [0] + [len(nodes) + i for i in range(len(bodies))]}],
               "nodes": nodes + bodies, "meshes": meshes, "materials": materials, "skins": [{"joints": list(range(len(RIG))), "skeleton": 0, "inverseBindMatrices": put(inverse, "MAT4", 5126)}],
               "accessors": accessors, "bufferViews": views}
        while len(blob) % 4:
            blob.append(0)
        doc["buffers"] = [{"byteLength": len(blob)}]
        text = json.dumps(doc, separators=(",", ":")).encode()
        text += b" " * (-len(text) % 4)
        with open(path, "wb") as out:
            out.write(struct.pack("<4sII", b"glTF", 2, 28 + len(text) + len(blob)) + struct.pack("<I4s", len(text), b"JSON") + text + struct.pack("<I4s", len(blob), b"BIN\0") + blob)
        print(f"{self.name}: {count} triangles, {points} vertices, {len(meshes)} meshes, {len(materials)} materials, {28 + len(text) + len(blob)} bytes")
