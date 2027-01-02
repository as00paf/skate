"""Hands on an edge, feet on a wall, and the body between them, for parkour_clips.py.

Same axes and units as skate_clips_rig.py, but he faces the wall: +Z goes into it, his left is +X. A place on the wall or
the edge stays where it is; a place on the chest or the hips goes along with them.

Usage: imported by parkour_clips.py (needs numpy, skate_clips_rig.py, skate_clips_motion.py).
"""
import numpy as np

import skate_clips_rig as rig
from skate_clips_motion import ease

FULL = .998
TWIST_SHARE, TWIST_MOST = .55, 75.
SHOULDER_TURN, SHOULDER_MOST = .45, 28.
GRAVITY = 9.81
SOFT, LOOSE = .7, .05


class Edge:
    """`middle` is between the hands, on the corner of the wall's face and its top. A hand is its wrist, UP over the
    corner and OUT from the wall, so the palm lies on it: as in the engine's ledge hold (LedgeHold.leftHand)."""
    UP, OUT = .03, .03

    def __init__(self, middle=(0., 2., .3), spread=.25):
        self.middle, self.spread = np.array(middle, float), spread

    def hand(self, side):
        return self.middle + (rig.SIDES[side] * self.spread, self.UP, -self.OUT)

    @property
    def wall(self):
        return self.middle[2]


def hand_turn(side, inward, up):
    """A hand palm down with its fingers ahead, turned to the other hand and with the fingers up."""
    m = rig.SIDES[side]
    turned = rig.turn(m * inward, -up)
    return np.stack([turned[:, 2] * m, turned[:, 1], np.cross(turned[:, 2] * m, turned[:, 1])], 1)


def flat_turn(side, inward, off):
    """A hand on a wall, fingers up, turned to the other hand and with the fingers off the wall."""
    return rig.rot("z", rig.SIDES[side] * inward) @ rig.rot("x", -90 - off) @ hand_turn(side, 0, 0)


def reached(far, longest, free):
    """How far the hand gets on its way to a place `far` away. A `free` hand (1) slows down before the arm is straight, or
    the elbow would snap when the place comes back into reach; one that holds on (0) goes all the way."""
    soft = longest * SOFT
    eased = far if far < soft else longest - (longest - soft) * np.exp((soft - far) / (longest - soft))
    return min(far, longest) * (1 - free) + eased * free


def to_point(body, side, wrist, elbow, hand, hold, curl, free=0.):
    """Bends the arm so the wrist is at `wrist`, the elbow pointing to `elbow`. Says how many metres it is too short.

    `hold` of 1 turns the hand as `hand` says, 0 leaves it in line with the forearm. `free`: see reached().
    """
    s, m, chest = body.s, rig.SIDES[side], body.turns["Spine2"]
    bones = [side + n for n in ("Shoulder", "Arm", "ForeArm", "Hand")]
    a, b = (np.linalg.norm(s.at(bones[i + 1]) - s.at(bones[i])) for i in (1, 2))
    body.put(bones[0], chest)
    root, rest = body.places[bones[0]], chest @ (s.at(bones[1]) - s.at(bones[0]))
    axis = np.cross(rest, wrist - root)
    angle = np.arctan2(np.linalg.norm(axis), np.dot(rest, wrist - root))
    lift = min(np.degrees(angle) * SHOULDER_TURN, SHOULDER_MOST)
    body.put(bones[0], about(axis, lift) @ chest)
    body.put(bones[1], body.turns[bones[0]])
    start = body.places[bones[1]]
    way = wrist - start
    far, way = np.linalg.norm(way), rig.unit(way)
    d = max(reached(far, (a + b) * FULL, free), abs(a - b) + .01)
    out = rig.unit(elbow - way * np.dot(elbow, way))
    along = (a * a - b * b + d * d) / (2 * d)
    joint = start + way * along + out * np.sqrt(max(a * a - along * along, 0))
    end = start + way * d
    upper, fore = rig.unit(joint - start), rig.unit(end - joint)
    hinge = rig.unit(np.cross(upper, fore)) * m
    turned = [np.stack([v * m, -hinge, np.cross(v * m, -hinge)], 1) for v in (upper, fore)]
    body.put(bones[1], turned[0], start)
    held = rig.between(turned[1], hand, hold)
    x, _, _, w = rig.quat(turned[1].T @ held)
    twist = (np.degrees(2 * np.arctan2(x, w)) + 180) % 360 - 180
    body.put(bones[2], turned[1] @ rig.rot("x", np.clip(twist * TWIST_SHARE, -TWIST_MOST, TWIST_MOST)), joint)
    body.put(bones[3], held, end)
    for finger in ("Index", "Middle", "Ring", "Pinky"):
        for i in (1, 2, 3):
            body.put(f"{side}Hand{finger}{i}", held @ rig.rot("z", -m * curl * (i * .8 + (finger != "Index") * .2)))
    for i in (1, 2, 3):
        body.put(f"{side}HandThumb{i}", held @ rig.rot("y", m * 9 * i))
    return far - d


def about(axis, deg):
    """The turn by `deg` about any axis."""
    n = np.linalg.norm(axis)
    if n < 1e-9:
        return np.eye(3)
    half = np.radians(deg) / 2
    return rig.matrix([*(np.asarray(axis) / n * np.sin(half)), np.cos(half)])


def on_wall(shoe, turned, toes, x, y, wall):
    """The ankle with the ball of the foot at (x, y) and the shoe's skin just touching the wall."""
    bent = shoe.hinge + (shoe.points - shoe.hinge) @ rig.rot("x", toes).T
    points = (shoe.points * (1 - shoe.share) + bent * shoe.share) @ turned.T
    ball = turned @ shoe.ball
    return np.array([x - ball[0], y - ball[1], wall - points[:, 2].max()])


class Climb:
    """One clip in the making: skate_clips_motion.Move without a board. Curves over time:

    hips (x, y, z); pelvis, chest, head (heading, pitch, roll); tip (degrees he leans away from the wall, wherever he faces);
    feet[side] and hands[side]: lists of (start, blend, space, Curve), the change of space takes `blend` up to `start`.
    "next edge" and "next wall" are the same after a hop by `step`. knees[side]: where the knee points, from the hips.
    held[bone]: when (from, to) a wrist or ankle must be in its place. For the hands on whole frames: the engine turns the
    bones straight from frame to frame, so a hand that lets go between two would leave too early.

    Feet, all with heading, pitch, roll, toes at the end: on the "wall" x, y of the ball and how far the shoe is off it; on
    the "top" x, z of the ball and how far the shoe is over it; on the "hips" x, y, z of the ankle from the hips; at a
    "place" the ankle itself. Hands, all with inward, up, hold, curl at the end: on the "edge" x outward, y, z from the
    edge's hand place; on the "chest" the same from between the shoulders; at a "place" the wrist itself; flat on the
    "wall" x, y of the wrist and how far it is off it, with inward and up for fingers that point up.
    """
    name, duration, loop = "", 1., False
    marks = {}
    held = {}
    step = (0., 0., 0.)
    # Whose weights the clip has for the engine's IK.
    limbs = ("Hand",)
    # See skate_clips_motion.Move.
    SLACK = 1.
    # Those weights as (time, weight), for a move that needs longer fades than its holds give; empty: from the holds.
    weights = ()
    # What the engine's IK leaves as the clip has it.
    own = ()

    def __init__(self, edge, shoes):
        self.edge, self.shoes = edge, shoes

    def holds(self, bone, t):
        return any(a - 1e-9 <= t <= b + 1e-9 for a, b in self.held.get(bone, ()))

    def free(self, side, t):
        """0 while the hand holds, 1 from LOOSE seconds after it lets go until as long before it catches."""
        return min(ease(max(a - t, t - b), 0, LOOSE) for a, b in self.held[side + "Hand"])

    def grip(self, side, t):
        """Where the wrist must be while it holds: the edge, or the next one in the second half."""
        return self.edge.hand(side) + np.multiply(self.step, t > self.duration / 2)

    def solids(self):
        """The walls he may not go into: (bottom, top, face)."""
        return [(-9., self.edge.middle[1], self.edge.wall)]

    def boxes(self):
        """What the pictures show: (low corner, high corner)."""
        reach = .9 + abs(self.step[0])
        return [((-reach, max(low, self.edge.middle[1] - 2.2), face), (reach, top, face + .5)) for low, top, face in self.solids()]

    def root(self, t):
        return 0.

    def hover(self, t):
        """There is no board under him."""
        return 0.

    def foot(self, side, t, run, hips, pelvis):
        row = run[3](t)
        if run[2].endswith("wall"):
            x, y, off, heading, pitch, roll, toes = row
            turned = rig.turn(heading, pitch, roll)
            at = on_wall(self.shoes[side], turned, toes, x, y, self.edge.wall - off)
            return at + np.multiply(self.step, run[2] == "next wall"), turned, toes
        x, y, z, heading, pitch, roll, toes = row
        if run[2] == "top":
            turned, flat = rig.turn(heading, pitch, roll), lambda px, pz: np.full(len(px), self.edge.middle[1])
            return self.shoes[side].ankle(turned, toes, x, y, z, flat), turned, toes
        if run[2] == "place":
            return np.array([x, y, z]), rig.turn(heading, pitch, roll), toes
        return hips + pelvis @ (x, y, z), pelvis @ rig.turn(heading, pitch, roll), toes

    def hand(self, side, t, run, chest, shoulders):
        x, y, z, inward, up, hold, curl = run[3](t)
        offset, turned = np.array([x * rig.SIDES[side], y, z]), hand_turn(side, inward, up)
        if run[2].endswith("edge"):
            return self.edge.hand(side) + offset + np.multiply(self.step, run[2] == "next edge"), turned, hold, curl
        if run[2] == "place":
            return np.array([x, y, z]), turned, hold, curl
        if run[2] == "wall":
            return np.array([x, y, self.edge.wall - z]), flat_turn(side, inward, up), hold, curl
        return shoulders + chest @ offset, chest @ turned, hold, curl

    @staticmethod
    def moving(runs, t, goal):
        i = max([k for k, r in enumerate(runs) if t >= r[0] - r[1]] or [0])
        now = goal(runs[i])
        if i == 0 or t >= runs[i][0]:
            return now
        old, w = goal(runs[i - 1]), ease(t, runs[i][0] - runs[i][1], runs[i][0])
        return [rig.between(a, b, w) if np.ndim(a) == 2 else a + (b - a) * w for a, b in zip(old, now)]

    def pose(self, body, t):
        """Returns a board, for motion.bake. `short` is what the limbs that hold on lack."""
        body.short, self.missing = 0., {}
        away = rig.rot("x", -self.tip(t)[0])
        hips, chest, head = (rig.rot("x", -self.tip(t)[0] * w) @ rig.turn(*c(t))
                             for c, w in ((self.pelvis, 1), (self.chest, 1), (self.head, .4)))
        body.put("Hips", hips, self.hips(t))
        for bone, w in (("Spine", .3), ("Spine1", .65), ("Spine2", 1.)):
            body.put(bone, rig.between(hips, chest, w))
        body.put("Neck", rig.between(chest, head, .45))
        body.put("Head", head)
        pelvis = away @ rig.turn(self.pelvis(t)[0])
        for side in rig.SIDES:
            ankle, foot, toes = self.moving(self.feet[side], t, lambda r: self.foot(side, t, r, self.hips(t), pelvis))
            body.short = 0.
            body.leg(side, ankle, foot, toes, pelvis @ self.knees[side](t))
            self.missing[side + "Foot"] = max(body.short, 0)
        rest = body.s.at("LeftArm") * (0, 1, 1) - body.s.at("Spine2")
        shoulders = body.places["Spine2"] + chest @ rest
        for side, m in rig.SIDES.items():
            wrist, turned, hold, curl = self.moving(self.hands[side], t, lambda r: self.hand(side, t, r, chest, shoulders))
            elbow = chest @ (self.elbows[side](t) * (m, 1, 1))
            self.missing[side + "Hand"] = max(to_point(body, side, wrist, elbow, turned, hold, curl, self.free(side, t)), 0)
        body.short = max([v for k, v in self.missing.items() if self.holds(k, t)] or [0.])
        return rig.Board((0, 0, 0), np.eye(3))


def thrown(at, place, speed, until, before=.02, step=.04):
    """Hips rows from `at`, when the last foot leaves the wall, on: only gravity pulls. They start a little `before`, so the
    curve has the whole speed at `at`."""
    (x, y, z), (vx, vy, vz) = place, speed
    return [(at + s, x + vx * s, y + vy * s - GRAVITY * s * s / 2, z + vz * s)
            for s in (-before, *np.arange(0, until - at + step, step))]


class Wrapped(Climb):
    """Another move, seen another way: `bones` says whose turn a bone takes, `flip` changes the places and turns."""

    def __init__(self, move, name, flip, moved=(0., 0., 0.)):
        super().__init__(move.edge, move.shoes)
        self.move, self.name, self.duration, self.loop, self.marks = move, name, move.duration, move.loop, move.marks
        self.flip, self.moved = flip, np.array(moved, float)
        self.limbs, self.own, self.weights = move.limbs, move.own, move.weights
        self.held, self.step = {self.bones(b): t for b, t in move.held.items()}, flip @ np.array(move.step, float)

    def bones(self, bone):
        return bone

    def there(self, place):
        return self.flip @ place + self.moved

    def grip(self, side, t):
        return self.there(self.move.grip(self.bones(side + "Hand")[:-4], t))

    def hips(self, t):
        return self.there(self.move.hips(t))

    def pose(self, body, t):
        other = rig.Body(body.s)
        board = self.move.pose(other, t)
        for bone in other.turns:
            turned = self.flip @ other.turns[self.bones(bone)] @ self.back()
            body.put(bone, turned, self.hips(t) if bone == "Hips" else None)
        body.short, self.missing = other.short, {self.bones(b): v for b, v in self.move.missing.items()}
        return board

    def back(self):
        return np.eye(3)


class Mirrored(Wrapped):
    """Another move, the other way round."""

    def __init__(self, move, name):
        super().__init__(move, name, np.diag([-1., 1., 1.]))

    def bones(self, bone):
        return bone.replace("Left", "Right") if "Left" in bone else bone.replace("Right", "Left")

    def back(self):
        return self.flip

    def solids(self):
        return self.move.solids()
