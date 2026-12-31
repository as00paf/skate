"""Bevelled blocks, balls, baked shading and the glTF file of the default humanoid (AST-130), for humanoid_looks.py beside it.

Usage: imported by humanoid_looks.py, not run alone. Needs Blender 5, whose python brings mathutils and numpy.

Metres, in the engine's own axes: +Y up, facing +Z, the left side at +X. humanoid_rig.json holds the 65 bones [name, parent, translation, rotation] at rest;
every clip of the engine is made for these names and this pose."""
import json
import os
import struct
import zlib

import numpy as np
from mathutils.bvhtree import BVHTree

with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "humanoid_rig.json")) as _f:
    RIG = json.load(_f)
_PREFIX = RIG[0][0][: -len("Hips")]
NAMES = [r[0][len(_PREFIX):] for r in RIG]
UV_PER_METRE = 2.5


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


def unit(v):
    v = np.array(v, float)
    return v / np.linalg.norm(v)


def frame(a, b, front):
    """Axes of a block from a to b: (across, front, along)."""
    along = unit(np.array(b, float) - a)
    front = np.array(front, float)
    front = unit(front - along * (front @ along))
    return np.cross(front, along), front, along


def smooth(points, count):
    """A soft curve through rows whose first column grows."""
    p = np.array(points, float)
    t = p[:, 0]
    d = np.diff(p, axis=0) / np.diff(t)[:, None]
    m = np.zeros_like(p)
    m[0], m[-1] = d[0], d[-1]
    for i in range(1, len(p) - 1):
        m[i] = np.where(d[i - 1] * d[i] > 0, 2 * d[i - 1] * d[i] / np.where(d[i - 1] + d[i] == 0, 1, d[i - 1] + d[i]), 0)
    out = []
    for x in np.linspace(t[0], t[-1], count):
        i = min(int(np.searchsorted(t, x, "right")) - 1, len(t) - 2)
        h = t[i + 1] - t[i]
        s = (x - t[i]) / h
        out.append((2 * s ** 3 - 3 * s ** 2 + 1) * p[i] + (s ** 3 - 2 * s ** 2 + s) * h * m[i] + (3 * s ** 2 - 2 * s ** 3) * p[i + 1] + (s ** 3 - s ** 2) * h * m[i + 1])
        out[-1][0] = x
    return np.array(out)


def _outline(w, d, r, n):
    """A rounded rectangle, 4 * (n + 1) points."""
    r = min(r, w * .999, d * .999)
    out = []
    for i, (sx, sy) in enumerate(((1, 1), (-1, 1), (-1, -1), (1, -1))):
        for k in range(n + 1):
            a = np.pi / 2 * (i + k / n)
            out.append((sx * (w - r) + r * np.cos(a), sy * (d - r) + r * np.sin(a)))
    return np.array(out)


def relief(size=512, seed=130):
    """Height of matte moulded plastic with a little wear, repeating at its borders: grain, shallow dents, fine scratches."""
    rng = np.random.default_rng(seed)
    fx, fy = np.meshgrid(np.fft.fftfreq(size) * size, np.fft.fftfreq(size) * size)
    f = np.hypot(fx, fy)
    noise = np.fft.fft2(rng.normal(size=(size, size)))
    band = lambda low, high: (lambda q: q / q.std())(np.fft.ifft2(noise * np.exp(-(f / high) ** 2) * (1 - np.exp(-(f / low) ** 2))).real)
    h = .16 * band(60, 130) + .55 * band(2, 7)
    y, x = np.mgrid[0:size, 0:size]
    worn = np.zeros((size, size))
    for _ in range(46):
        a, long, wide, deep = rng.uniform(0, np.pi), rng.uniform(14, 70), rng.uniform(.6, 1.1), rng.uniform(.5, 1.5)
        cx, cy = rng.uniform(0, size, 2)
        dx, dy = (x - cx + size / 2) % size - size / 2, (y - cy + size / 2) % size - size / 2
        u, v = dx * np.cos(a) + dy * np.sin(a), -dx * np.sin(a) + dy * np.cos(a)
        worn = np.maximum(worn, deep * np.exp(-(v / wide) ** 2) * np.clip(1 - (u / long) ** 2, 0, 1))
    return h - worn, worn


def png(rgb):
    h, w, _ = rgb.shape
    raw = b"".join(b"\0" + rgb[i].tobytes() for i in range(h))
    chunk = lambda kind, data: struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw, 9)) + chunk(b"IEND", b"")


def colour(hexa):
    c = np.array([int(hexa[i:i + 2], 16) / 255 for i in (0, 2, 4)])
    return [round(float(x), 5) for x in np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4)]


class Model:
    def __init__(self, name, looks):
        """looks: {material: (hex colour, roughness)}."""
        self.name, self.looks, self.solids = name, looks, []

    def solid(self, v, faces, bone, part, look, tone=None, flat=50):
        """A closed surface of polygons. bone: a name, or {bone: share for each point}. tone: how bright each face is."""
        v = np.array(v, float)
        t, of = [], []
        for i, q in enumerate(faces):
            for k in range(1, len(q) - 1):
                t.append((q[0], q[k], q[k + 1]))
                of.append(i)
        t, of = np.array(t), np.array(of)
        n = np.cross(v[t[:, 1]] - v[t[:, 0]], v[t[:, 2]] - v[t[:, 0]])
        good = np.linalg.norm(n, axis=1) > 1e-10
        t, of, n = t[good], of[good], n[good]
        if np.einsum("ij,ij->i", v[t[:, 0]] - v.mean(axis=0), n).sum() < 0:
            t, n = t[:, ::-1], -n
        way = n / np.linalg.norm(n, axis=1, keepdims=True)
        near = [[] for _ in v]
        for i, q in enumerate(t):
            for p in q:
                near[p].append(i)
        corner = np.zeros((len(t), 3, 3))                 # big faces decide the normal, so flat sides stay flat and bevels look round
        limit = np.cos(np.radians(flat))
        for i, q in enumerate(t):
            for k, p in enumerate(q):
                same = [j for j in near[p] if way[j] @ way[i] > limit]
                corner[i, k] = unit(n[same].sum(axis=0))
        share = np.zeros((len(v), len(NAMES)))
        for b, s in (bone if isinstance(bone, dict) else {bone: 1.0}).items():
            share[:, NAMES.index(b)] = s
        self.solids.append((v, t, corner, way, share, part, look, np.ones(len(t)) if tone is None else np.array(tone, float)[of]))

    def block(self, origin, axes, rings, bone, part, look="shell", bevel=.006, corners=3, grooves=(), steps=2, worn=1.0):
        """A bevelled block. rings: (along, half across, half front, corner radius[, shift across, shift front]); grooves: places along it with a thin seam;
        bevel: one width, or one for each end."""
        across, front, along = (np.array(q, float) for q in axes)
        r = np.array([[*q, 0.0, 0.0][:6] for q in rings], float)
        at = lambda x: np.array([x, *(np.interp(x, r[:, 0], r[:, i]) for i in range(1, 6))])

        def less(q, by):
            return np.array([q[0], max(q[1] - by, 1e-4), max(q[2] - by, 1e-4), max(q[3] - by * .6, 1e-4), q[4], q[5]])
        low, high = r[0, 0], r[-1, 0]
        first, last = bevel if isinstance(bevel, tuple) else (bevel, bevel)
        seq = []                                           # (ring, brightness of the band after it)
        for k in range(steps + 1):
            a = np.pi / 2 * k / steps
            seq.append((less(np.r_[low + first * (1 - np.cos(a)), at(low + first)[1:]], first * (1 - np.sin(a))), worn))
        middle = [(q, 1.0) for q in r if low + first * 1.2 < q[0] < high - last * 1.2]
        for g in grooves:
            w, deep = .0016, .0030
            middle = [m for m in middle if abs(m[0][0] - g) > w * 2.2]
            middle += [(at(g - w * 1.9), worn), (less(at(g - w), deep), .30), (less(at(g + w), deep), worn), (at(g + w * 1.9), 1.0)]
        seq[-1] = (seq[-1][0], 1.0)
        seq += sorted(middle, key=lambda m: m[0][0])
        for k in range(steps + 1):
            a = np.pi / 2 * k / steps
            seq.append((less(np.r_[high - last * (1 - np.sin(a)), at(high - last)[1:]], last * (1 - np.cos(a))), worn))
        n = 4 * (corners + 1)
        v, faces, tone = [], [], []
        for q, _ in seq:
            o = _outline(q[1], q[2], q[3], corners)
            v += list(np.array(origin, float) + along * q[0] + across * (o[:, :1] + q[4]) + front * (o[:, 1:] + q[5]))
        for i in range(len(seq) - 1):
            for k in range(n):
                m = (k + 1) % n
                faces.append((i * n + k, i * n + m, (i + 1) * n + m, (i + 1) * n + k))
                edge = corners > 1 and k % (corners + 1) == corners // 2 and seq[i][1] == 1.0
                tone.append((1.0 + worn) / 2 if edge else seq[i][1])
        for base in (0, (len(seq) - 1) * n):
            faces.append(tuple(range(base, base + n)))
            tone.append(1.0)
        v = np.array(v)
        self.solid(v, faces, bone(v) if callable(bone) else bone, part, look, tone)

    def ball(self, at, r, bone, part, look="joint", sides=16, up=(0, 1, 0), seam=0.0):
        """A ball about a joint; seam: how deep the thin line about its middle is."""
        r = np.broadcast_to(np.array(r, float), 3)
        a = unit(up)
        b = unit(np.cross(a, (0, 0, 1) if abs(a[2]) < .9 else (1, 0, 0)))
        c = np.cross(a, b)
        rows = sides // 2
        angles = [np.pi * i / rows for i in range(1, rows)]
        rings = [(np.cos(q), np.sin(q), 1.0) for q in angles]
        if seam:
            i = len(rings) // 2
            rings[i:i + 1] = [(.050, 1.0, 1.0), (.030, 1.0 - seam, .45), (-.030, 1.0 - seam, 1.0), (-.050, 1.0, 1.0)]
        v, faces, tone = [a], [], []
        for h, w, _ in rings:
            v += [a * h + (b * np.cos(q) + c * np.sin(q)) * w for q in np.linspace(0, 2 * np.pi, sides, endpoint=False)]
        v.append(-a)
        last = len(v) - 1
        for k in range(sides):
            m = (k + 1) % sides
            faces += [(0, 1 + k, 1 + m), (last, last - sides + m, last - sides + k)]
            tone += [1.0, 1.0]
            for i in range(len(rings) - 1):
                p = 1 + i * sides
                faces.append((p + k, p + sides + k, p + sides + m, p + m))
                tone.append(rings[i][2])
        self.solid(np.array(v) * r + at, faces, bone, part, look, tone)

    def _shade(self, v, n, tree, rays):
        """How open a point is, 0 to 1, over a hand's width."""
        a = unit(np.cross(n, (0, 1, 0) if abs(n[1]) < .8 else (1, 0, 0)))
        b = np.cross(n, a)
        start, shut = v + n * .0012, 0.0
        for x, y, z in rays:
            hit = tree.ray_cast(start, a * x + b * y + n * z, .075)
            if hit[0] is not None:
                shut += 1 - hit[3] / .075
        return 1 - shut / len(rays)

    def save(self, path):
        points, faces, base = [], [], 0
        for v, t, *_ in self.solids:
            points += [tuple(q) for q in v]
            faces += [tuple(int(i) + base for i in q) for q in t]
            base += len(v)
        tree = BVHTree.FromPolygons(points, faces)
        k = np.arange(40) + .5
        z, a = np.sqrt(1 - k / 40), np.pi * (1 + 5 ** .5) * k
        rays = np.stack([np.sqrt(k / 40) * np.cos(a), np.sqrt(k / 40) * np.sin(a), z], axis=1)
        groups = {}
        for v, t, corner, way, share, part, look, tone in self.solids:
            at = v[t]
            known = {}
            shade = np.zeros(at.shape[:2])
            for i in range(len(t)):
                for c in range(3):
                    key = (int(t[i, c]), *np.round(corner[i, c] * 20).astype(int))
                    if key not in known:
                        known[key] = self._shade(v[t[i, c]], corner[i, c], tree, rays)
                    shade[i, c] = known[key]
            light = (.40 + .60 * shade ** 1.3) * tone[:, None] / 1.18
            axis = np.abs(way).argmax(axis=1)
            uv = np.stack([np.where(axis[:, None] == 0, at[..., 2], at[..., 0]), np.where(axis[:, None] == 1, at[..., 2], at[..., 1])], axis=-1) * UV_PER_METRE
            groups.setdefault((part, look), []).append([q.reshape(-1, q.shape[-1]) for q in (at, corner, uv, light[..., None], share[t])])
        blob, views, accessors, meshes, count, total = bytearray(), [], [], [], 0, 0

        def view(data, target=None):
            while len(blob) % 4:
                blob.append(0)
            views.append({"buffer": 0, "byteOffset": len(blob), "byteLength": len(data)} | ({"target": target} if target else {}))
            blob.extend(data)
            return len(views) - 1

        def put(data, kind, code, target=None, bounds=False, **more):
            a = {"bufferView": view(data.tobytes(), target), "componentType": code, "count": len(data), "type": kind} | more
            if bounds:
                a |= {"min": data.min(axis=0).tolist(), "max": data.max(axis=0).tolist()}
            accessors.append(a)
            return len(accessors) - 1
        looks = list(self.looks)
        for (part, look), chunks in sorted(groups.items()):
            v, n, uv, light, share = (np.concatenate([c[i] for c in chunks]) for i in range(5))
            key = np.concatenate([np.round(v * 1e5), np.round(n * 50), np.round(uv * 1e4), np.round(light * 60)], axis=1).astype(np.int64)
            _, first, index = np.unique(key, axis=0, return_index=True, return_inverse=True)
            index = index.reshape(-1)
            share = share[first]
            ids = np.argsort(-share, axis=1)[:, :4]
            w = np.take_along_axis(share, ids, 1)
            w /= w.sum(axis=1, keepdims=True)
            ids[w == 0] = 0
            tint = np.repeat(np.clip(light[first], 0, 1), 4, axis=1)
            tint[:, 3] = 1
            at = {"POSITION": put(v[first].astype("<f4"), "VEC3", 5126, 34962, True), "NORMAL": put(n[first].astype("<f4"), "VEC3", 5126, 34962),
                  "TEXCOORD_0": put(uv[first].astype("<f4"), "VEC2", 5126, 34962), "COLOR_0": put(np.round(tint * 255).astype("u1"), "VEC4", 5121, 34962, normalized=True),
                  "JOINTS_0": put(ids.astype("<u2"), "VEC4", 5123, 34962), "WEIGHTS_0": put(w.astype("<f4"), "VEC4", 5126, 34962)}
            meshes.append({"name": part, "primitives": [{"attributes": at, "indices": put(index.astype("<u4"), "SCALAR", 5125, 34963), "material": looks.index(look)}]})
            count, total = count + len(index) // 3, total + len(first)
        height, worn = relief()
        dx, dy = (np.roll(height, -1, 1) - np.roll(height, 1, 1)) * .22, (np.roll(height, -1, 0) - np.roll(height, 1, 0)) * .22
        normal = np.stack([-dx, dy, np.ones_like(dx)], axis=-1)
        normal /= np.linalg.norm(normal, axis=-1, keepdims=True)
        rough = np.clip(.90 + .035 * height - .16 * worn, 0, 1)
        shine = np.stack([np.ones_like(rough), rough, np.zeros_like(rough)], axis=-1)
        images = [{"mimeType": "image/png", "name": n, "bufferView": view(png(np.round(p * 255).astype("u1")))} for n, p in (("humanoid_relief", normal * .5 + .5), ("humanoid_shine", shine))]
        nodes = [{"name": r[0], "translation": r[2], "rotation": r[3]} for r in RIG]
        for i, r in enumerate(RIG):
            if r[1] >= 0:
                nodes[r[1]].setdefault("children", []).append(i)
        bodies = [{"name": f"{self.name}_{m['name']}_{i}", "mesh": i, "skin": 0} for i, m in enumerate(meshes)]
        inverse = np.array([np.linalg.inv(b).T for b in BIND], "<f4").reshape(-1, 16)
        materials = [{"name": f"humanoid_{name}", "normalTexture": {"index": 0},
                      "pbrMetallicRoughness": {"baseColorFactor": colour(hexa) + [1.0], "roughnessFactor": rough, "metallicFactor": 0.0, "metallicRoughnessTexture": {"index": 1}}} for name, (hexa, rough) in self.looks.items()]
        doc = {"asset": {"version": "2.0", "generator": "tools/scripts/humanoid_looks.py"}, "scene": 0, "scenes": [{"nodes": [0] + [len(nodes) + i for i in range(len(bodies))]}],
               "nodes": nodes + bodies, "meshes": meshes, "materials": materials, "images": images, "samplers": [{"wrapS": 10497, "wrapT": 10497, "magFilter": 9729, "minFilter": 9987}],
               "textures": [{"source": 0, "sampler": 0}, {"source": 1, "sampler": 0}], "skins": [{"joints": list(range(len(RIG))), "skeleton": 0, "inverseBindMatrices": put(inverse, "MAT4", 5126)}],
               "accessors": accessors, "bufferViews": views}
        while len(blob) % 4:
            blob.append(0)
        doc["buffers"] = [{"byteLength": len(blob)}]
        text = json.dumps(doc, separators=(",", ":")).encode()
        text += b" " * (-len(text) % 4)
        with open(path, "wb") as out:
            out.write(struct.pack("<4sII", b"glTF", 2, 28 + len(text) + len(blob)) + struct.pack("<I4s", len(text), b"JSON") + text + struct.pack("<I4s", len(blob), b"BIN\0") + blob)
        skinned = sum(1 for i in range(len(RIG)) if any((s[4][:, i] > 0).any() for s in self.solids))
        print(f"{self.name}: {count} triangles, {total} vertices, {len(meshes)} meshes, {skinned} skinned bones, {28 + len(text) + len(blob)} bytes")
