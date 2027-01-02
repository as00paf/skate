"""Says where James's shoes, shins and, with --hands, his hands go through the board in a clip that carries the board as the track `Mount`.

It reads the finished .skanim, so it measures what the engine plays: the skin's own triangles against the board's mesh
(deck, trucks and wheels), at every step. A depth is how far a point of the board is inside the shoe, shin or hand. It exits
with 1 when one is over the limit. Fix the keys, not the limit.

Usage: (needs numpy, skate_clips_rig.py, skate_clips_skin.py, assets/Models/james.glb and skateboard.obj)

    uv run --no-project --with numpy python tools/scripts/skate_clips_overlap.py CLIP.skanim...
        [--rate 120] [--limit 0.5] [--from T] [--to T] [--all] [--hands]
"""
import argparse
import concurrent.futures
import functools
import json
import os
import sys

sys.dont_write_bytecode = True
import numpy as np

import skate_clips_rig as rig
import skate_clips_skin as skins

MODELS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "assets", "Models")
SPACING, COARSE = .003, .006
WATCHED = ("foot", "shin", "hand")


class Clip:
    def __init__(self, path):
        clip = json.load(open(path))
        self.duration, self.tracks = clip["duration"], {}
        for t in clip["tracks"]:
            keys = t["keys"]
            self.tracks[t["bone"], t["path"]] = np.array([k["time"] for k in keys]), np.array([k["value"] for k in keys])

    def turned(self, bone, t):
        if (bone, "ROTATION") not in self.tracks:
            return np.eye(3)
        times, rows = self.tracks[bone, "ROTATION"]
        i = int(np.clip(np.searchsorted(times, t, side="right") - 1, 0, max(len(times) - 2, 0)))
        if len(times) == 1:
            return rig.matrix(rows[0])
        u = np.clip((t - times[i]) / (times[i + 1] - times[i]), 0, 1)
        return rig.between(rig.matrix(rows[i]), rig.matrix(rows[i + 1]), u)

    def moved(self, bone, t):
        times, rows = self.tracks.get((bone, "TRANSLATION"), (np.zeros(1), np.zeros((1, 3))))
        return np.array([np.interp(t, times, rows[:, k]) for k in range(3)])

    def world(self, skeleton, t):
        out = {}
        for bone in skeleton.names:
            up, own = skeleton.parent[bone], np.eye(4)
            own[:3, :3], own[:3, 3] = self.turned(bone, t), self.moved(bone, t)
            out[bone] = (out[up] if up else np.eye(4)) @ skeleton.bind[bone] @ own
        return out

    def board(self, t):
        """Its turn, and the place of the point where the wheels stand."""
        turned = self.turned("Mount", t)
        return turned, self.moved("Mount", t) - (0, rig.BOARD_CENTRE, 0) - turned @ (0, rig.BOARD_CENTRE, 0)


def board_points(path):
    """Points all over the board's surface, the part each is on, and a few of them for a first look."""
    out = skins.spread(skins.obj(path), SPACING)
    part = np.where(out[:, 1] >= rig.DECK_BOTTOM - 1e-3, "deck", np.where(np.abs(out[:, 0]) > .0635, "wheel", "truck"))
    _, few = np.unique(np.floor(out / COARSE), axis=0, return_index=True)
    return out, part, few


def holes(points, faces):
    """The open edges of the surface, one list per hole."""
    _, same = np.unique(np.round(points, 5), axis=0, return_inverse=True)
    same = same.reshape(-1)
    edges = {}
    for t in faces:
        for a, b in ((t[0], t[1]), (t[1], t[2]), (t[2], t[0])):
            edges[same[a], same[b]] = a, b
    groups = []
    for (p, q), (a, b) in edges.items():
        if (q, p) in edges:
            continue
        touching = [g for g in groups if {p, q} & g[0]]
        groups = [g for g in groups if g not in touching]
        groups.append(({p, q}.union(*(g[0] for g in touching)), [(a, b)] + [e for g in touching for e in g[1]]))
    return [g[1] for g in groups]


def inside(p, tri):
    """Whether each point is in the closed surface, by the winding number."""
    total = np.zeros(len(p))
    for s in range(0, len(p), 400):
        a, b, c = (tri[None, :, k] - p[s:s + 400, None] for k in range(3))
        la, lb, lc = (np.linalg.norm(x, axis=2) for x in (a, b, c))
        over = np.einsum("pti,pti->pt", a, np.cross(b, c))
        under = la * lb * lc + (a * b).sum(2) * lc + (b * c).sum(2) * la + (c * a).sum(2) * lb
        total[s:s + 400] = np.arctan2(over, under).sum(1) / (2 * np.pi)
    return np.abs(total) > .5


def distance(p, tri):
    """From each point to the nearest triangle."""
    best = np.full(len(p), 1e9)
    a, b, c = tri[:, 0], tri[:, 1], tri[:, 2]
    normal = np.cross(b - a, c - a)
    size = np.linalg.norm(normal, axis=1)
    keep = size > 1e-12
    a, b, c, normal = a[keep], b[keep], c[keep], normal[keep] / size[keep, None]
    for i, q in enumerate(p):
        off = ((q - a) * normal).sum(1)
        flat = q - off[:, None] * normal
        over = np.ones(len(a), bool)
        for s, e in ((a, b), (b, c), (c, a)):
            along = e - s
            over &= (np.cross(along, flat - s) * normal).sum(1) >= 0
            u = np.clip(((q - s) * along).sum(1) / np.maximum((along * along).sum(1), 1e-18), 0, 1)
            best[i] = min(best[i], np.linalg.norm(q - s - u[:, None] * along, axis=1).min())
        if over.any():
            best[i] = min(best[i], np.abs(off[over]).min())
    return best


class Limb:
    """A shoe or a shin, with lids on its holes. The lids count for inside, not as a surface to come out of."""

    def __init__(self, part):
        self.part, self.name = part, part.name.replace("Ch06_", "").split("_Ch06")[0]
        self.holes = holes(part.points, part.faces)

    def deepest(self, world, turned, place, points, few):
        """Depth, and which board point: None when nothing touches."""
        v = (self.part.pose(world) - place) @ turned
        near = few[((points[few] > v.min(0)) & (points[few] < v.max(0))).all(1)]
        if not len(near):
            return None
        skin = v[self.part.faces]
        lids = [np.stack([np.stack([v[b], v[a], v[[a for a, _ in ring]].mean(0)]) for a, b in ring]) for ring in self.holes]
        shell = np.concatenate([skin, *lids])
        near = near[inside(points[near], shell)]
        if not len(near):
            return None
        best = points[near[int(distance(points[near], skin).argmax())]]
        near = np.flatnonzero((np.abs(points - best) < COARSE).all(1))
        near = near[inside(points[near], shell)]
        depth = distance(points[near], skin)
        return depth.max(), near[int(depth.argmax())]


@functools.cache
def stage():
    james = os.path.join(MODELS, "james.glb")
    skeleton = rig.Skeleton(james)
    limbs = [Limb(p) for p in skins.parts(james, skeleton.rest) if any(w in p.name for w in WATCHED)]
    return skeleton, limbs, board_points(os.path.join(MODELS, "skateboard.obj"))


@functools.cache
def clip_of(path):
    return Clip(path)


def look(path, t, hands=False):
    """Every overlap at a time: the limb, how deep in centimetres, where on the board."""
    skeleton, limbs, (points, on, few) = stage()
    clip = clip_of(path)
    world, (turned, place), out = clip.world(skeleton, t), clip.board(t), []
    for limb in limbs:
        if "hand" in limb.name and not hands:
            continue
        hit = limb.deepest(world, turned, place, points, few)
        if hit:
            x, y, z = points[hit[1]] * 100
            out.append((limb.name, hit[0] * 100, f"at the {on[hit[1]]} ({x:.1f}, {y:.1f}, {z:.1f})"))
    return out


def main():
    args = argparse.ArgumentParser()
    args.add_argument("clips", nargs="+")
    args.add_argument("--rate", type=float, default=120.)
    args.add_argument("--limit", type=float, default=.5, help="centimetres")
    args.add_argument("--from", dest="start", type=float, default=0.)
    args.add_argument("--to", dest="end", type=float)
    args.add_argument("--all", action="store_true", help="every step with an overlap, not only those over the limit")
    args.add_argument("--hands", action="store_true", help="the hands too, in a clip where they hold the board")
    a = args.parse_args()
    bad = False
    with concurrent.futures.ProcessPoolExecutor(max_workers=6) as pool:
        for path in a.clips:
            length, worst, over = Clip(path).duration, {}, 0
            end = min(a.end or length, length)
            times = np.append(np.arange(a.start, end - 1e-6, 1 / a.rate), end)
            for t, hits in zip(times, pool.map(look, [path] * len(times), times, [a.hands] * len(times), chunksize=4)):
                for name, depth, _ in hits:
                    if depth > worst.get(name, (0,))[0]:
                        worst[name] = depth, t
                shown = [h for h in hits if a.all or h[1] > a.limit]
                over += any(h[1] > a.limit for h in hits)
                if shown:
                    print(f"  {t:.3f} s: " + "; ".join(f"{n} {d:.2f} cm {where}" for n, d, where in shown))
            bad |= over > 0
            most = ", ".join(f"{n} {d:.2f} cm at {t:.3f} s" for n, (d, t) in sorted(worst.items())) or "nothing touches"
            verdict = f"OVER in {over} of {len(times)} steps" if over else f"ok in {len(times)} steps"
            print(f"{os.path.basename(path)}: {verdict}, deepest: {most}")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
