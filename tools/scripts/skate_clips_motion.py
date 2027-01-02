"""Keys over time become poses, and poses a .skanim. See skate_clips.py.

Usage: imported by skate_clips.py (needs numpy, skate_clips_rig.py).
"""
import json

import numpy as np

import skate_clips_rig as rig

FPS = 60
REST = np.array([0., -rig.BOARD_CENTRE, 0.])


class Curve:
    """Rows of (time, values...), smooth through every key and never past one."""

    def __init__(self, rows, loop=None):
        rows = sorted(rows, key=lambda r: r[0])
        if loop:
            n = len(rows)
            rows = [(r[0] + k * loop, *r[1:]) for k in (-1, 0, 1) for r in rows]
            rows = rows[max(0, n - 2):2 * n + 2]
        self.t = np.array([r[0] for r in rows], float)
        self.v = np.array([r[1:] for r in rows], float)
        self.m = np.zeros_like(self.v)
        if len(rows) > 2:
            h, d = np.diff(self.t)[:, None], np.diff(self.v, axis=0) / np.diff(self.t)[:, None]
            a, b = 2 * h[1:] + h[:-1], h[1:] + 2 * h[:-1]
            with np.errstate(divide="ignore", invalid="ignore"):
                self.m[1:-1] = np.where(d[:-1] * d[1:] > 0, (a + b) / (a / d[:-1] + b / d[1:]), 0)

    def __call__(self, t):
        if t <= self.t[0] or len(self.t) == 1:
            return self.v[0].copy()
        if t >= self.t[-1]:
            return self.v[-1].copy()
        i = int(np.searchsorted(self.t, t, side="right")) - 1
        h = self.t[i + 1] - self.t[i]
        u = (t - self.t[i]) / h
        return (self.v[i] * (1 + 2 * u) * (1 - u) ** 2 + self.m[i] * h * u * (1 - u) ** 2
                + self.v[i + 1] * u * u * (3 - 2 * u) + self.m[i + 1] * h * u * u * (u - 1))


def ease(t, a, b):
    u = np.clip((t - a) / max(b - a, 1e-9), 0, 1)
    return u * u * (3 - 2 * u)


class Move:
    """One clip in the making. The hooks give the pose at a time, in the world: the ground is at 0.

    `feet[side]` is a list of (start, blend, space, Curve): from `start - blend` to `start` the foot goes over from
    the one before. Spaces: "deck" and "ground" rows are x, z of the ball, the gap under the sole, heading, pitch,
    roll, toes; "air" rows are x, y, z of the ankle on top of the root's rise, then the same turns.
    """
    name, duration, loop = "", 1., False
    marks = {}
    # Share of the usual slack of the keys; less where a hand has to stay on the board.
    SLACK = 1.

    def wear(self, shoes, deck):
        """{side: skate_clips_skin.Shoe} and the skate_clips_skin.Deck they stand on. Before any pose."""
        self.shoes, self.deck = shoes, deck
        return self

    def root(self, t):
        """How high the game's jump has the rider."""
        return 0.

    def hover(self, t):
        """How high the board has the rider over the ground."""
        return rig.RIDE_HEIGHT

    def ground(self, t):
        """How far the ground has gone back."""
        return 0.

    def aside(self, t):
        """How far the ground has gone to the heel side."""
        return 0.

    def board(self, t):
        return rig.Board((0, self.root(t), 0), np.eye(3))

    def goal(self, side, t, run, board):
        space, curve = run[2], run[3]
        x, y, z, heading, pitch, roll, toes = curve(t)
        if space == "air":
            return np.array([x, y + self.root(t), z]), rig.turn(heading, pitch, roll), toes, heading
        turned = rig.turn(heading, pitch, roll)
        if space == "ground":
            flat = lambda px, pz: np.zeros(len(px))
            return self.shoes[side].ankle(turned, toes, x + self.aside(t), y - self.ground(t), z, flat), turned, toes, heading
        ankle = self.shoes[side].ankle(turned, toes, x, y, z, self.deck)
        yaw = np.degrees(np.arctan2(-board.turned[0, 2], board.turned[2, 2]))
        return board.world(ankle), board.turned @ turned, toes, heading + yaw

    def lean(self, t):
        """Degrees the body leans to the toe side over the board."""
        return 0.

    def foot(self, side, t, board):
        runs = self.feet[side]
        i = max([k for k, r in enumerate(runs) if t >= r[0] - r[1]] or [0])
        now = self.goal(side, t, runs[i], board)
        if i == 0 or t >= runs[i][0]:
            return now
        old, w = self.goal(side, t, runs[i - 1], board), ease(t, runs[i][0] - runs[i][1], runs[i][0])
        return (old[0] + (now[0] - old[0]) * w, rig.between(old[1], now[1], w), old[2] + (now[2] - old[2]) * w,
                old[3] + (now[3] - old[3]) * w)

    def pose(self, body, t):
        board = self.board(t)
        body.short = 0.
        lean = self.lean(t)
        hips, chest, head = (rig.rot("z", lean * w) @ rig.turn(*c(t))
                             for c, w in ((self.pelvis, 1), (self.chest, .8), (self.head, .25)))
        body.put("Hips", hips, rig.rot("z", lean) @ self.hips(t))
        for bone, w in (("Spine", .3), ("Spine1", .65), ("Spine2", 1.)):
            body.put(bone, rig.between(hips, chest, w))
        body.put("Neck", rig.between(chest, head, .45))
        body.put("Head", head)
        for side, m in rig.SIDES.items():
            ankle, foot, toes, heading = self.foot(side, t, board)
            way = rig.turn(heading)[:, 2] + rig.turn(self.pelvis(t)[0])[:, 2] * .8 + self.knees[side](t)
            body.leg(side, ankle, foot, toes, way)
            a = self.arms[side](t)
            body.arm(side, a[:3], a[3:6], (a[6], 0), a[7])
        return board


def thin(times, values, slack):
    """The keys that are needed for straight lines between them to stay within `slack`."""
    keep, stack = {0, len(times) - 1}, [(0, len(times) - 1)]
    while stack:
        a, b = stack.pop()
        if b - a < 2:
            continue
        u = ((times[a + 1:b] - times[a]) / (times[b] - times[a]))[:, None]
        off = np.abs(values[a + 1:b] - (values[a] + (values[b] - values[a]) * u)).max(1)
        k = int(off.argmax())
        if off[k] > slack:
            keep.add(a + 1 + k)
            stack += [(a, a + 1 + k), (a + 1 + k, b)]
    return sorted(keep)


def bake(move, skeleton, start=0., end=None, name=None, loop=None, marks=None):
    """The .skanim as a dict, with the board as the track `Mount`: its own middle, from where it rests.

    `marks` are the names of the move's marks that go in this part. The engine sends each as an event, so a mark where
    two parts meet belongs to one of them.
    """
    end = move.duration if end is None else end
    n = int(round((end - start) * FPS))
    times = np.linspace(0, end - start, n + 1)
    moves, turns = {}, {}
    for t in times:
        body = rig.Body(skeleton)
        board = move.pose(body, start + t)
        drop = move.root(start + t) + move.hover(start + t)
        tracks = body.tracks(drop)
        centre = board.centre() - (0, drop, 0) - REST
        tracks["Mount"] = (centre, rig.quat(board.turned))
        for bone, (at, q) in tracks.items():
            moves.setdefault(bone, []).append(at)
            row = turns.setdefault(bone, [])
            row.append(-q if row and np.dot(row[-1], q) < 0 else q)
    out = []
    for bone in turns:
        for path, rows, slack in (("TRANSLATION", moves[bone], .0004), ("ROTATION", turns[bone], .0012)):
            rows = np.array(rows)
            if path == "TRANSLATION" and bone not in ("Hips", "Mount"):
                rows, at = rows[:1], [0]
            else:
                at = thin(times, rows, slack * move.SLACK)
                at = at[:1] if np.ptp(rows, axis=0).max() < 1e-6 else at
            keys = [{"time": round(float(times[i]), 5), "value": [round(float(v), 5) + 0. for v in rows[i]]} for i in at]
            out.append({"bone": bone, "path": path, "interpolation": "LINEAR", "keys": keys})
    events = [{"time": round(t - start, 5), "name": n} for n, t in move.marks.items() if marks is None or n in marks]
    return {"version": 1, "name": name or move.name, "fps": float(FPS), "duration": round(end - start, 5),
            "loop": move.loop if loop is None else loop, "humanoid": True, "mirrored": False, "tracks": out,
            "events": events, "ikCurves": [], "warpWindows": []}


def save(path, clip):
    with open(path, "w", newline="\n") as f:
        json.dump(clip, f, separators=(",", ":"))
        f.write("\n")
