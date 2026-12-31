"""Bevelled blocks, balls, the baked texture atlas and the glTF files of Jimbo, the default humanoid (AST-130), for jimbo.py beside it.

Usage: imported by jimbo.py, not run alone. Needs Blender 5, whose python brings bpy, mathutils and numpy.

Every piece is made twice from the same numbers: a fine one with round bevels, seams and grooves, and a light one that is saved. What the light one lacks is baked
into the atlas: colour with shading and worn edges, normals, roughness. Left and right pieces share their place in it.

Metres, in the engine's own axes: +Y up, facing +Z, the left side at +X. jimbo_rig.json holds the 65 bones [name, parent, translation, rotation] at rest;
every clip of the engine is made for these names and this pose."""
import json
import os
import struct
import tempfile

import bpy
import numpy as np
from mathutils.bvhtree import BVHTree

with open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "jimbo_rig.json")) as _f:
    RIG = json.load(_f)
_PREFIX = RIG[0][0][: -len("Hips")]
NAMES = [r[0][len(_PREFIX):] for r in RIG]
PARENT = {r[0][len(_PREFIX):]: RIG[r[1]][0][len(_PREFIX):] if r[1] >= 0 else "" for r in RIG}
ATLAS = 2048
PAD = 6                                      # empty pixels about a chart, filled with its border so that smaller mips do not bleed
GRAIN_PER_METRE = 2.5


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


def outline(w, d, r, n):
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
    h = .10 * band(60, 130) + .55 * band(2, 7)
    y, x = np.mgrid[0:size, 0:size]
    worn = np.zeros((size, size))
    for _ in range(46):
        a, long, wide, deep = rng.uniform(0, np.pi), rng.uniform(14, 70), rng.uniform(.6, 1.1), rng.uniform(.5, 1.5)
        cx, cy = rng.uniform(0, size, 2)
        dx, dy = (x - cx + size / 2) % size - size / 2, (y - cy + size / 2) % size - size / 2
        u, v = dx * np.cos(a) + dy * np.sin(a), -dx * np.sin(a) + dy * np.cos(a)
        worn = np.maximum(worn, deep * np.exp(-(v / wide) ** 2) * np.clip(1 - (u / long) ** 2, 0, 1))
    return h - worn, worn


def jpeg(rgb, quality):
    """rgb: rows from the top, 0 to 1. Blender writes the file, because its python has no other JPEG writer."""
    h, w, _ = rgb.shape
    image = bpy.data.images.new("atlas", w, h, alpha=False)
    image.colorspace_settings.name = "Non-Color"
    image.pixels.foreach_set(np.concatenate([rgb[::-1], np.ones((h, w, 1))], axis=-1).astype("f4").ravel())
    image.file_format = "JPEG"
    with tempfile.TemporaryDirectory() as folder:
        path = os.path.join(folder, "atlas.jpg")
        image.save(filepath=path, quality=quality)
        with open(path, "rb") as f:
            return f.read()


def colour(hexa):
    c = np.array([int(hexa[i:i + 2], 16) / 255 for i in (0, 2, 4)])
    return [round(float(x), 5) for x in np.where(c <= .04045, c / 12.92, ((c + .055) / 1.055) ** 2.4)]


class Mesh:
    """Triangles of a closed surface of polygons, with a soft normal per corner: big faces decide it, so flat sides stay flat and bevels look round."""

    def __init__(self, v, faces, tone=None, uv=None, chart=None, flat=50):
        """tone: how bright each face is; uv: for each face the place of its points on its chart, in metres; chart: the chart of each face."""
        self.v = v = np.array(v, float)
        t, of, at = [], [], []
        for i, q in enumerate(faces):
            for k in range(1, len(q) - 1):
                t.append((q[0], q[k], q[k + 1]))
                of.append(i)
                at.append((uv[i][0], uv[i][k], uv[i][k + 1]) if uv else ((0, 0),) * 3)
        t, of, at = np.array(t), np.array(of), np.array(at, float)
        n = np.cross(v[t[:, 1]] - v[t[:, 0]], v[t[:, 2]] - v[t[:, 0]])
        good = np.linalg.norm(n, axis=1) > 1e-10
        t, of, at, n = t[good], of[good], at[good], n[good]
        if np.einsum("ij,ij->i", v[t[:, 0]] - v.mean(axis=0), n).sum() < 0:
            t, at, n = t[:, ::-1], at[:, ::-1], -n
        way = n / np.linalg.norm(n, axis=1, keepdims=True)
        near = [[] for _ in v]
        for i, q in enumerate(t):
            for p in q:
                near[p].append(i)
        self.normal = np.zeros((len(t), 3, 3))
        limit = np.cos(np.radians(flat))
        for i, q in enumerate(t):
            for k, p in enumerate(q):
                j = near[p]
                self.normal[i, k] = unit(n[j][way[j] @ way[i] > limit].sum(axis=0))
        self.t, self.way, self.uv = t, way, at
        self.chart = np.zeros(len(t), int) if chart is None else np.array(chart)[of]
        face = np.ones(len(t)) if tone is None else np.array(tone, float)[of]
        size = np.linalg.norm(n, axis=1)
        total, weight = np.zeros(len(v)), np.zeros(len(v))
        for k in range(3):
            np.add.at(total, t[:, k], face * size)
            np.add.at(weight, t[:, k], size)
        self.tone = (total / np.maximum(weight, 1e-12))[t]
        self.tree = BVHTree.FromPolygons([tuple(q) for q in v], [tuple(map(int, q)) for q in t])

    def holds(self, p):
        near = self.tree.find_nearest(tuple(p))
        return (np.array(near[0]) - p) @ np.array(near[1]) > .0006


class Piece:
    def __init__(self, fine, light, bone, part, look, detail, ball):
        self.fine, self.light, self.bone, self.part, self.look, self.detail, self.ball = fine, light, bone, part, look, detail, ball

    def share(self):
        out = np.zeros((len(self.light.v), len(NAMES)))
        for b, s in (self.bone if isinstance(self.bone, dict) else {self.bone: 1.0}).items():
            out[:, NAMES.index(b)] = s
        return out

    def hidden_by(self, other):
        """True when what lies inside the other one stays there however the joints bend."""
        if other is self or not isinstance(self.bone, str) or not isinstance(other.bone, str) or (other.part == "headwear") != (self.part == "headwear"):
            return False
        return other.bone == self.bone or (other.ball and PARENT[other.bone] == self.bone)


class Model:
    def __init__(self, name, looks, materials):
        """looks: {name: (hex colour, roughness, material)}; materials: {material: the hex colour its part of the atlas is multiplied by}."""
        self.name, self.looks, self.materials, self.pieces, self.scale = name, looks, materials, [], None

    def _add(self, fine, light, bone, part, look, detail, ball=False):
        move = (lambda v: v) if self.scale is None else (lambda v: self.scale[0] + (np.array(v) - self.scale[0]) * self.scale[1])
        light = Mesh(move(light[0]), *light[1:])
        self.pieces.append(Piece(Mesh(move(fine[0]), *fine[1:]), light, bone(light.v) if callable(bone) else bone, part, look, detail, ball))

    def block(self, origin, axes, rings, bone, part, look="shell", bevel=.006, corners=2, grooves=(), worn=1.0, keep=(), slack=.0012, detail=1.0):
        """A bevelled block. rings: (along, half across, half front, corner radius[, shift across, shift front]); grooves: places along it with a thin seam;
        bevel: one width, or one for each end; corners: how many faces a corner of the light one has; keep: places along it where the light one needs a ring;
        slack: how far the light one may miss the shape; detail: its share of the atlas."""
        origin, across, front, along = (np.array(q, float) for q in (origin, *axes))
        r = np.array([[*q, 0.0, 0.0][:6] for q in rings], float)
        at = lambda x: np.array([x, *(np.interp(x, r[:, 0], r[:, i]) for i in range(1, 6))])

        def less(q, by):
            return np.array([q[0], max(q[1] - by, 1e-4), max(q[2] - by, 1e-4), max(q[3] - by * .6, 1e-4), q[4], q[5]])
        low, high = r[0, 0], r[-1, 0]
        first, last = bevel if isinstance(bevel, tuple) else (bevel, bevel)

        def sweep(steps, inner, seams):
            seq = []                                       # (ring, brightness of the band after it)
            for k in range(steps + 1):
                a = np.pi / 2 * k / steps
                seq.append((less(np.r_[low + first * (1 - np.cos(a)), at(low + first)[1:]], first * (1 - np.sin(a))), worn))
            middle = [(q, 1.0) for q in inner if low + first * 1.2 < q[0] < high - last * 1.2]
            for g in seams:
                w, deep = .0016, .0030
                middle = [m for m in middle if abs(m[0][0] - g) > w * 2.4]
                middle += [(at(g - w * 2.0), worn), (at(g - w * 1.2), .55), (less(at(g - w * .8), deep), .12), (less(at(g + w * .8), deep), .55), (at(g + w * 1.2), worn), (at(g + w * 2.0), 1.0)]
            seq[-1] = (seq[-1][0], 1.0)
            seq += sorted(middle, key=lambda m: m[0][0])
            for k in range(steps + 1):
                a = np.pi / 2 * k / steps
                seq.append((less(np.r_[high - last * (1 - np.sin(a)), at(high - last)[1:]], last * (1 - np.cos(a))), worn))
            return seq

        def skin(seq, corners):
            n = 4 * (corners + 1)
            v, faces, tone = [], [], []
            for q, _ in seq:
                o = outline(q[1], q[2], q[3], corners)
                v += list(origin + along * q[0] + across * (o[:, :1] + q[4]) + front * (o[:, 1:] + q[5]))
            for i in range(len(seq) - 1):
                for k in range(n):
                    m = (k + 1) % n
                    faces.append((i * n + k, i * n + m, (i + 1) * n + m, (i + 1) * n + k))
                    edge = corners > 1 and abs(k % (corners + 1) - (corners - 1) / 2) <= 1 and seq[i][1] == 1.0
                    tone.append((1.0 + worn) / 2 if edge else seq[i][1])
            faces += [tuple(range(n - 1, -1, -1)), tuple(range((len(seq) - 1) * n, len(seq) * n))]
            tone += [1.0, 1.0]
            return np.array(v), faces, tone, n
        keep = [at(x) for x in keep]
        inner = [r[0]]
        for i in range(1, len(r)):                         # drop every ring that a straight line between its neighbours replaces
            if i < len(r) - 1:
                a, b = inner[-1], r[i + 1]
                between = r[(r[:, 0] > a[0]) & (r[:, 0] < b[0])]
                if all(np.abs(a + (b - a) * (q[0] - a[0]) / (b[0] - a[0]) - q)[[1, 2, 4, 5]].max() < slack for q in between):
                    continue
            inner.append(r[i])
        inner = [q for q in inner if all(abs(q[0] - x[0]) > .006 for x in keep)] + keep
        fine = skin(sweep(5, r, grooves), 6)[:3]
        seq = sweep(1, inner, ())
        v, faces, _, n = skin(seq, corners)
        grid = v.reshape(len(seq), n, 3)
        big = int(np.argmax([q[1] + q[2] for q, _ in seq]))
        u = np.r_[0, np.cumsum(np.linalg.norm(np.roll(grid[big], -1, 0) - grid[big], axis=1))]
        h = np.r_[0, np.cumsum(np.linalg.norm(np.diff(grid, axis=0), axis=2).mean(axis=1))]
        right = np.cross(across, front) @ along > 0
        u = u if right else -u
        uv = [((u[k], h[i]), (u[k + 1], h[i]), (u[k + 1], h[i + 1]), (u[k], h[i + 1])) for i in range(len(seq) - 1) for k in range(n)]
        for q, top in ((seq[0][0], False), (seq[-1][0], True)):
            o = outline(q[1], q[2], q[3], corners)
            uv.append([(x if top == right else -x, y) for x, y in (o if top else o[::-1])])
        chart = [0] * (len(faces) - 2) + [1, 2]
        self._add(fine, (v, faces, None, uv, chart), bone, part, look, detail)

    def ball(self, at, r, bone, part, look="joint", sides=12, up=(0, 1, 0), seam=0.0, detail=.7):
        """A ball about a joint; sides: of the light one; seam: how deep the thin line about its middle is."""
        r = np.broadcast_to(np.array(r, float), 3)
        a = unit(up)
        b = unit(np.cross(a, (0, 0, 1) if abs(a[2]) < .9 else (1, 0, 0)))
        c = np.cross(a, b)

        def skin(sides, seam):
            rows = sides // 2
            rings = [(np.cos(q), np.sin(q), 1.0) for q in (np.pi * i / rows for i in range(1, rows))]
            if seam:
                i = len(rings) // 2
                rings[i:i + 1] = [(.050, 1.0, .8), (.030, 1.0 - seam, .35), (-.030, 1.0 - seam, .8), (-.050, 1.0, 1.0)]
            v, faces, tone, uv = [a], [], [], []
            long = np.pi * r.mean()
            for h, w, _ in rings:
                v += [a * h + (b * np.cos(q) + c * np.sin(q)) * w for q in np.linspace(0, 2 * np.pi, sides, endpoint=False)]
            v.append(-a)
            last = len(v) - 1
            y = [long * (1 - np.arccos(np.clip(h, -1, 1)) / np.pi) for h, *_ in rings]
            x = 2 * long / sides
            for k in range(sides):
                m = (k + 1) % sides
                faces += [(0, 1 + k, 1 + m), (last, last - sides + m, last - sides + k)]
                uv += [((k * x + x / 2, long), (k * x, y[0]), (k * x + x, y[0])), ((k * x + x / 2, 0), (k * x + x, y[-1]), (k * x, y[-1]))]
                tone += [1.0, 1.0]
                for i in range(len(rings) - 1):
                    p = 1 + i * sides
                    faces.append((p + k, p + sides + k, p + sides + m, p + m))
                    uv.append(((k * x, y[i]), (k * x, y[i + 1]), (k * x + x, y[i + 1]), (k * x + x, y[i])))
                    tone.append(rings[i][2])
            return np.array(v) * r + at, faces, tone, uv
        fine, light = skin(32, seam), skin(sides, 0.0)
        self._add(fine[:3], (*light[:2], None, light[3]), bone, part, look, detail, ball=True)

    def _open(self, piece, tree):
        """How open each corner of the fine surface is, 0 to 1, over a hand's width."""
        k = np.arange(48) + .5
        z, a = np.sqrt(1 - k / 48), np.pi * (1 + 5 ** .5) * k
        rays = np.stack([np.sqrt(k / 48) * np.cos(a), np.sqrt(k / 48) * np.sin(a), z], axis=1)
        mesh, known = piece.fine, {}
        out = np.zeros(mesh.t.shape)
        for i, q in enumerate(mesh.t):
            for c, p in enumerate(q):
                n = mesh.normal[i, c]
                key = (int(p), *np.round(n * 10).astype(int))
                if key not in known:
                    x = unit(np.cross(n, (0, 1, 0) if abs(n[1]) < .8 else (1, 0, 0)))
                    start, shut = mesh.v[p] + n * .0012, 0.0
                    for d in rays @ np.array([x, np.cross(n, x), n]):
                        hit = tree.ray_cast(start, d, .075)
                        if hit[0] is not None:
                            shut += 1 - hit[3] / .075
                    known[key] = 1 - shut / len(rays)
                out[i, c] = known[key]
        return out

    def _trim(self):
        """Drops the triangles that lie inside another piece for good."""
        gone = 0
        for p in self.pieces:
            others = [q for q in self.pieces if p.hidden_by(q)]
            m, keep = p.light, []
            for t in m.t:
                a, b, c = m.v[t]
                spots = (a, b, c, (a + b) / 2, (b + c) / 2, (c + a) / 2, (a + b + c) / 3)
                keep.append(not all(any(o.light.holds(s) for o in others) for s in spots))
            keep = np.array(keep)
            gone += (~keep).sum()
            m.t, m.normal, m.way, m.uv, m.chart = m.t[keep], m.normal[keep], m.way[keep], m.uv[keep], m.chart[keep]
        self.pieces = [p for p in self.pieces if len(p.light.t)]
        return gone

    def _pack(self):
        """Gives every chart its place; a right piece takes the place of the left one. The uv become pixels from the top left."""
        slots, count = {}, {}
        for p in self.pieces:
            kind = p.part.rsplit("_", 1)[0] if p.part.endswith(("_left", "_right")) else p.part
            number = count[p.part] = count.get(p.part, -1) + 1
            for c in np.unique(p.light.chart):
                slots.setdefault((kind, number, int(c)), []).append((p, p.light.chart == c))
        boxes = []
        for users in slots.values():
            low = np.min([p.light.uv[on].min(axis=(0, 1)) for p, on in users], axis=0)
            size = np.max([p.light.uv[on].max(axis=(0, 1)) for p, on in users], axis=0) - low
            boxes.append([users, low, size, size[1] > size[0], users[0][0].detail])

        def place(scale):
            sizes = [np.ceil((b[2][::-1] if b[3] else b[2]) * scale * b[4]).astype(int) + 2 * PAD for b in boxes]
            line, out = np.zeros(ATLAS, int), {}           # the lowest free row of every column
            for i in sorted(range(len(boxes)), key=lambda i: (-sizes[i][1], -sizes[i][0])):
                w, h = sizes[i]
                if w > ATLAS:
                    return None
                tops = np.lib.stride_tricks.sliding_window_view(line, w).max(axis=1)
                x = int(np.argmin(tops))
                y = int(tops[x])
                if y + h > ATLAS:
                    return None
                line[x:x + w] = y + h
                out[i] = (x, y)
            return out
        low, high = 100.0, 6000.0
        while high - low > 5:
            middle = (low + high) / 2
            low, high = (middle, high) if place(middle) else (low, middle)
        for i, corner in place(low).items():
            users, start, size, turned, detail = boxes[i]
            for p, on in users:
                q = (p.light.uv[on] - start) * low * detail
                if turned:
                    q = np.stack([q[..., 1], size[0] * low * detail - q[..., 0]], axis=-1)
                    tall = size[0]
                else:
                    tall = size[1]
                q[..., 1] = tall * low * detail - q[..., 1]
                p.light.uv[on] = q + corner + PAD
        return low

    def _tangents(self, m):
        e, f = m.v[m.t[:, 1]] - m.v[m.t[:, 0]], m.v[m.t[:, 2]] - m.v[m.t[:, 0]]
        a, b = m.uv[:, 1] - m.uv[:, 0], m.uv[:, 2] - m.uv[:, 0]
        size = a[:, 0] * b[:, 1] - a[:, 1] * b[:, 0]
        assert (size < 0).all(), "a mirrored or empty chart: the engine's shader has no sign for it"
        way = (e * b[:, 1:2] - f * a[:, 1:2]) / size[:, None]
        way /= np.linalg.norm(way, axis=1, keepdims=True)
        key = np.concatenate([np.repeat(m.t.reshape(-1, 1), 1, 1), np.round(m.normal.reshape(-1, 3) * 50), np.round(m.uv.reshape(-1, 2) * 8)], axis=1).astype(int)
        _, at = np.unique(key, axis=0, return_inverse=True)
        at = at.reshape(-1)
        total = np.zeros((at.max() + 1, 3))
        np.add.at(total, at, np.repeat(way, 3, axis=0))
        t, n = total[at].reshape(-1, 3, 3), m.normal
        t = t - n * (t * n).sum(axis=-1, keepdims=True)
        return t / np.linalg.norm(t, axis=-1, keepdims=True)

    def _bake(self):
        size = ATLAS * ATLAS
        points, faces, base = [], [], 0
        for p in self.pieces:
            points += [tuple(q) for q in p.fine.v]
            faces += [tuple(int(i) + base for i in q) for q in p.fine.t]
            base += len(p.fine.v)
        tree = BVHTree.FromPolygons(points, faces)
        height, scratch = relief()
        slope = [(np.roll(height, -1, i) - np.roll(height, 1, i)) * .22 for i in (1, 0)]
        tile = len(height)
        normal, light, count = np.zeros((size, 3)), np.zeros(size), np.zeros(size)
        paint, rough, painted = np.zeros((size, 3)), np.zeros(size), np.zeros(size, bool)
        for p in self.pieces:
            m, fine = p.light, p.fine
            m.tangent = self._tangents(m)
            open_ = self._open(p, tree)
            spots, tri, bary = [], [], []
            for i, q in enumerate(m.uv):                   # every pixel whose middle is in the triangle, or just beside it
                low, high = np.floor(q.min(axis=0)).astype(int) - 1, np.ceil(q.max(axis=0)).astype(int) + 1
                x, y = (g.ravel() for g in np.meshgrid(np.arange(low[0], high[0]), np.arange(low[1], high[1])))
                a = np.stack([x + .5 - q[0, 0], y + .5 - q[0, 1]], axis=1)
                w = a @ np.linalg.inv(np.array([q[1] - q[0], q[2] - q[0]]))
                w = np.column_stack([1 - w.sum(axis=1), w])
                tall = np.array([np.linalg.norm(np.cross(np.r_[q[(k + 2) % 3] - q[(k + 1) % 3], 0], np.r_[q[k] - q[(k + 1) % 3], 0])) / np.linalg.norm(q[(k + 2) % 3] - q[(k + 1) % 3]) for k in range(3)])
                on = (w * tall > -.75).all(axis=1)
                spots.append(y[on] * ATLAS + x[on])
                tri.append(np.full(on.sum(), i))
                bary.append(w[on])
            spots, tri, bary = np.concatenate(spots), np.concatenate(tri), np.concatenate(bary)
            order = np.argsort(-bary.min(axis=1), kind="stable")
            spots, order = (lambda s: (s[0], order[s[1]]))(np.unique(spots[order], return_index=True))
            tri, bary = tri[order], np.clip(bary[order], 0, 1)
            bary /= bary.sum(axis=1, keepdims=True)
            mix = lambda q, i, w: np.einsum("ij,ij...->i...", w, q[i])
            at, n, t = mix(m.v[m.t], tri, bary), mix(m.normal, tri, bary), mix(m.tangent, tri, bary)
            b = mix(np.cross(m.normal, m.tangent), tri, bary)
            way = n / np.linalg.norm(n, axis=1, keepdims=True)
            hits = np.zeros(len(at), int)
            where = np.zeros((len(at), 3))
            for i, (o, d) in enumerate(zip(at, way)):
                hit = fine.tree.ray_cast(o + d * .005, -d, .014)
                if hit[0] is None:
                    hit = fine.tree.find_nearest(o)
                where[i], hits[i] = hit[0], hit[2]
            a, e, f = (fine.v[fine.t[hits, k]] for k in range(3))
            e, f, g = e - a, f - a, where - a
            ee, ef, ff, ge, gf = ((x * y).sum(axis=1) for x, y in ((e, e), (e, f), (f, f), (g, e), (g, f)))
            d = np.maximum(ee * ff - ef * ef, 1e-24)
            w = np.stack([np.zeros(len(d)), (ff * ge - ef * gf) / d, (ee * gf - ef * ge) / d], axis=1)
            w[:, 0] = 1 - w[:, 1] - w[:, 2]
            w = np.clip(w, 0, 1)
            w /= w.sum(axis=1, keepdims=True)
            true = mix(fine.normal, hits, w)
            true /= np.linalg.norm(true, axis=1, keepdims=True)
            shade, tone = mix(open_, hits, w), mix(fine.tone, hits, w)
            side = np.abs(true) ** 4
            side /= side.sum(axis=1, keepdims=True)
            push, h, worn = np.zeros((len(at), 3)), np.zeros(len(at)), np.zeros(len(at))
            for axis, (i, j) in enumerate(((2, 1), (0, 2), (0, 1))):
                x, y = (np.floor(where[:, k] * GRAIN_PER_METRE * tile + 37 * axis).astype(int) % tile for k in (i, j))
                push[:, i] += side[:, axis] * slope[0][y, x]
                push[:, j] += side[:, axis] * slope[1][y, x]
                h += side[:, axis] * height[y, x]
                worn += side[:, axis] * scratch[y, x]
            tone = np.where(tone > 1, 1 + (tone - 1) * np.clip(1 + .45 * h, .3, 1.5), tone)
            np.add.at(light, spots, (.40 + .60 * shade ** 1.3) * tone * (1 + .05 * worn) / 1.18)
            np.add.at(count, spots, 1)
            new = ~painted[spots]                          # the right side fills only what the left one has not
            if new.any():
                painted[spots] = True
                true = true - (push - true * (push * true).sum(axis=1, keepdims=True))
                local = np.linalg.solve(np.stack([t, b, n], axis=-1), true[..., None])[..., 0]
                normal[spots[new]] = (local / np.linalg.norm(local, axis=1, keepdims=True))[new]
                hexa, dull, _ = self.looks[p.look]
                paint[spots[new]] = colour(hexa)
                rough[spots[new]] = (np.clip(.90 + .035 * h - .16 * worn, 0, 1) * dull)[new]
        done = count > 0
        print(f"atlas: {done.mean():.0%} used")
        light[done] /= count[done]
        rgb = np.clip(paint * light[:, None], 0, 1)
        rgb = np.where(rgb <= .0031308, rgb * 12.92, 1.055 * rgb ** (1 / 2.4) - .055)
        maps = [q.reshape(ATLAS, ATLAS, -1) for q in (rgb, normal * .5 + .5, rough)]
        done = done.reshape(ATLAS, ATLAS)
        for q, empty in zip(maps, (maps[0][done].mean(axis=0), (.5, .5, 1), .9)):
            q[~done] = empty
        for _ in range(PAD + 2):
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                near = np.roll(done, (dy, dx), (0, 1)) & ~done
                for q in maps:
                    q[near] = np.roll(q, (dy, dx), (0, 1))[near]
                done = done | near
        half = maps[2].reshape(ATLAS // 2, 2, ATLAS // 2, 2).mean(axis=(1, 3))
        return maps[0], maps[1], np.stack([np.ones_like(half), half, np.zeros_like(half)], axis=-1)

    def save(self, path):
        print(f"{self.name}: {self._trim()} hidden triangles dropped, {self._pack():.0f} pixels a metre")
        maps = self._bake()
        looks = list(self.materials)
        groups = {}
        for p in self.pieces:
            m = p.light
            groups.setdefault((p.part, looks.index(self.looks[p.look][2])), []).append([q.reshape(-1, q.shape[-1]) for q in (m.v[m.t], m.normal, m.tangent, m.uv / ATLAS, p.share()[m.t])])
        parts = [(part, look, *(np.concatenate([c[i] for c in chunks]) for i in range(5))) for (part, look), chunks in sorted(groups.items())]
        images = [(f"jimbo_{n}", jpeg(q, quality)) for n, q, quality in zip(("colour", "relief", "shine"), maps, (90, 90, 88))]
        materials = [{"name": f"jimbo_{name}", "normalTexture": {"index": 1}, "pbrMetallicRoughness": {
            "baseColorFactor": colour(tint) + [1.0], "baseColorTexture": {"index": 0}, "metallicFactor": 0.0, "metallicRoughnessTexture": {"index": 2}}} for name, tint in self.materials.items()]
        write_glb(path, self.name, parts, materials, images)


def write_glb(path, name, parts, materials, images=()):
    """A model on the default skeleton. parts: (mesh name, material number, positions, normals, tangents or None, uv or None, bone shares), three rows a triangle."""
    blob, views, accessors, meshes, count, total, used = bytearray(), [], [], [], {}, 0, set()

    def view(data, target=None):
        while len(blob) % 4:
            blob.append(0)
        views.append({"buffer": 0, "byteOffset": len(blob), "byteLength": len(data)} | ({"target": target} if target else {}))
        blob.extend(data)
        return len(views) - 1

    def put(data, kind, code, target=None, bounds=False):
        a = {"bufferView": view(data.tobytes(), target), "componentType": code, "count": len(data), "type": kind}
        if bounds:
            a |= {"min": data.min(axis=0).tolist(), "max": data.max(axis=0).tolist()}
        accessors.append(a)
        return len(accessors) - 1
    for part, look, v, n, t, uv, share in parts:
        key = np.concatenate([np.round(v * 1e5), np.round(n * 50)] + ([np.round(t * 50), np.round(uv * ATLAS * 8)] if t is not None else []), axis=1).astype(np.int64)
        _, first, index = np.unique(key, axis=0, return_index=True, return_inverse=True)
        index, share = index.reshape(-1), share[first]
        ids = np.argsort(-share, axis=1)[:, :4]
        w = np.take_along_axis(share, ids, 1)
        w /= w.sum(axis=1, keepdims=True)
        ids[w == 0] = 0
        used |= set(ids[w > 0].tolist())
        at = {"POSITION": put(v[first].astype("<f4"), "VEC3", 5126, 34962, True), "NORMAL": put(n[first].astype("<f4"), "VEC3", 5126, 34962)}
        if t is not None:
            at |= {"TANGENT": put(np.column_stack([t[first], np.ones(len(first))]).astype("<f4"), "VEC4", 5126, 34962), "TEXCOORD_0": put(uv[first].astype("<f4"), "VEC2", 5126, 34962)}
        at |= {"JOINTS_0": put(ids.astype("<u2"), "VEC4", 5123, 34962), "WEIGHTS_0": put(w.astype("<f4"), "VEC4", 5126, 34962)}
        meshes.append({"name": part, "primitives": [{"attributes": at, "indices": put(index.astype("<u2"), "SCALAR", 5123, 34963), "material": look}]})
        count[part] = count.get(part, 0) + len(index) // 3
        total += len(first)
    pictures = [{"mimeType": "image/jpeg", "name": n, "bufferView": view(data)} for n, data in images]
    nodes = [{"name": r[0], "translation": r[2], "rotation": r[3]} for r in RIG]
    for i, r in enumerate(RIG):
        if r[1] >= 0:
            nodes[r[1]].setdefault("children", []).append(i)
    bodies = [{"name": f"{name}_{m['name']}_{i}", "mesh": i, "skin": 0} for i, m in enumerate(meshes)]
    inverse = np.array([np.linalg.inv(b).T for b in BIND], "<f4").reshape(-1, 16)
    doc = {"asset": {"version": "2.0", "generator": "tools/scripts/jimbo.py"}, "scene": 0, "scenes": [{"nodes": [0] + [len(nodes) + i for i in range(len(bodies))]}],
           "nodes": nodes + bodies, "meshes": meshes, "materials": materials, "skins": [{"joints": list(range(len(RIG))), "skeleton": 0, "inverseBindMatrices": put(inverse, "MAT4", 5126)}],
           "accessors": accessors, "bufferViews": views}
    if pictures:
        doc |= {"images": pictures, "samplers": [{"wrapS": 33071, "wrapT": 33071, "magFilter": 9729, "minFilter": 9987}], "textures": [{"source": i, "sampler": 0} for i in range(len(pictures))]}
    while len(blob) % 4:
        blob.append(0)
    doc["buffers"] = [{"byteLength": len(blob)}]
    text = json.dumps(doc, separators=(",", ":")).encode()
    text += b" " * (-len(text) % 4)
    with open(path, "wb") as out:
        out.write(struct.pack("<4sII", b"glTF", 2, 28 + len(text) + len(blob)) + struct.pack("<I4s", len(text), b"JSON") + text + struct.pack("<I4s", len(blob), b"BIN\0") + blob)
    print(count)
    print(f"{name}: {sum(count.values())} triangles, {total} vertices, {len(meshes)} meshes, {len(used)} skinned bones, {28 + len(text) + len(blob)} bytes")
