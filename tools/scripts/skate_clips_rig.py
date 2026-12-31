"""James and the board for skate_clips.py: a pose given as places and turns becomes the bones' own turns.

Metres and degrees, the engine's axes: +Y up, +Z the board's nose, the rider's chest to -X (regular). A heading of 0
looks at the nose and 90 across the board to the toe side. Every turn here is a turn away from the T-pose.

Usage: imported by skate_clips.py (needs numpy).
"""
import json
import struct

import numpy as np

DECK_TOP, LENGTH, HALF_WIDTH, KICK_START, KICK_RISE = .096, .81, .10, .27, .035
TRUCK_Z, WHEEL_X, DECK_BOTTOM = .23, .08, .084
RIDE_HEIGHT, BOARD_CENTRE = .1, .05
SIDES = {"Left": 1, "Right": -1}
UP = np.array([0., 1., 0.])


def rot(axis, deg):
    a, c, s = "xyz".index(axis), np.cos(np.radians(deg)), np.sin(np.radians(deg))
    i, j = (a + 1) % 3, (a + 2) % 3
    m = np.eye(3)
    m[i, i], m[i, j], m[j, i], m[j, j] = c, -s, s, c
    return m


def turn(heading, pitch=0, roll=0):
    """Pitch: the front goes down. Roll: the left side goes up."""
    return rot("y", -heading) @ rot("x", pitch) @ rot("z", roll)


def unit(v):
    return np.asarray(v, float) / np.linalg.norm(v)


def frame(along, ahead):
    """Columns: along, then as near to ahead as it can be, then their cross product."""
    a = unit(along)
    b = unit(np.asarray(ahead, float) - a * np.dot(ahead, a))
    return np.stack([a, b, np.cross(a, b)], 1)


def quat(m):
    """[x, y, z, w]"""
    t = np.trace(m)
    if t > 0:
        s = np.sqrt(t + 1) * 2
        q = [(m[2, 1] - m[1, 2]) / s, (m[0, 2] - m[2, 0]) / s, (m[1, 0] - m[0, 1]) / s, s / 4]
    else:
        i = int(np.argmax(np.diag(m)))
        j, k = (i + 1) % 3, (i + 2) % 3
        s = np.sqrt(max(m[i, i] - m[j, j] - m[k, k] + 1, 1e-12)) * 2
        q = [0, 0, 0, (m[k, j] - m[j, k]) / s]
        q[i], q[j], q[k] = s / 4, (m[j, i] + m[i, j]) / s, (m[k, i] + m[i, k]) / s
    return unit(q)


def matrix(q):
    x, y, z, w = unit(q)
    return np.array([[1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                     [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                     [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)]])


def between(a, b, t):
    """The turn part of the way from a to b, the short way."""
    p, q = quat(a), quat(b)
    d = np.dot(p, q)
    q, d = (q, d) if d >= 0 else (-q, -d)
    if d > .9995:
        return matrix(p + (q - p) * t)
    o = np.arccos(d)
    return matrix((np.sin((1 - t) * o) * p + np.sin(t * o) * q) / np.sin(o))


class Skeleton:
    """The rest pose of a glTF skin with Mixamo names."""

    def __init__(self, path):
        data = open(path, "rb").read()
        nodes = json.loads(data[20:20 + struct.unpack_from("<I", data, 12)[0]])["nodes"]
        self.parent, self.bind, self.rest, self.names = {}, {}, {}, []
        short = {i: n["name"].split("_", 1)[1] for i, n in enumerate(nodes) if n.get("name", "").startswith("mixamo")}
        above = {c: i for i, n in enumerate(nodes) for c in n.get("children", [])}
        for i, name in short.items():
            n, m = nodes[i], np.eye(4)
            if "matrix" in n:
                m = np.array(n["matrix"]).reshape(4, 4).T
            else:
                m[:3, :3], m[:3, 3] = matrix(n.get("rotation", [0, 0, 0, 1])), n.get("translation", [0, 0, 0])
            self.parent[name], self.bind[name] = short.get(above.get(i)), m
            up = self.parent[name]
            self.rest[name] = (self.rest[up] if up else np.eye(4)) @ m
            self.names.append(name)

    def at(self, name):
        return self.rest[name][:3, 3]


class Body:
    """Poses the skeleton: `turns` holds each bone's turn from the T-pose, `places` where its joint is."""

    def __init__(self, skeleton):
        self.s, self.turns, self.places, self.short = skeleton, {}, {}, 0.

    def put(self, bone, turned, place=None):
        up = self.s.parent[bone]
        if place is None:
            place = self.places[up] + self.turns[up] @ (self.s.at(bone) - self.s.at(up))
        self.turns[bone], self.places[bone] = turned, np.asarray(place, float)

    def leg(self, side, ankle, foot, toes, knee):
        """knee: the way it points. Remembers how far the ankle was out of reach."""
        s = self.s
        hip, mid, end = (side + n for n in ("UpLeg", "Leg", "Foot"))
        self.put(hip, self.turns["Hips"])
        start, r1, r2 = self.places[hip], s.at(mid) - s.at(hip), s.at(end) - s.at(mid)
        a, b, way = np.linalg.norm(r1), np.linalg.norm(r2), ankle - start
        far = np.linalg.norm(way)
        self.short = max(self.short, far - (a + b) * .998)
        d, way = min(far, (a + b) * .998), unit(way)
        out = unit(knee - way * np.dot(knee, way))
        along = (a * a - b * b + d * d) / (2 * d)
        joint = start + way * along + out * np.sqrt(max(a * a - along * along, 0))
        ahead = np.array([0., 0., 1.])
        for bone, r, goal in ((hip, r1, joint - start), (mid, r2, start + way * d - joint)):
            self.turns[bone] = frame(goal, out if bone == hip else out + way * .2) @ frame(r, ahead).T
            self.put(bone, self.turns[bone], start if bone == hip else joint)
        self.put(end, foot, start + way * d)
        self.put(side + "ToeBase", foot @ rot("x", toes))

    def arm(self, side, upper, fore, wrist=(0, 0), curl=22):
        """The ways of the two arm bones as (out, up, ahead) of the chest."""
        m, chest = SIDES[side], self.turns["Spine2"]
        way = lambda v: chest @ (unit(v) * (m, 1, 1))
        lift = np.clip(unit(upper)[1] + .3, 0, 1.2)
        self.put(side + "Shoulder", chest @ rot("z", m * 22 * lift))
        u, f = way(upper), way(fore)
        hinge = unit(np.cross(u, f)) * m
        for bone, along in (("Arm", u), ("ForeArm", f)):
            self.put(side + bone, np.stack([along * m, -hinge, np.cross(along * m, -hinge)], 1))
        hand = self.turns[side + "ForeArm"] @ rot("z", -m * wrist[0]) @ rot("y", -m * wrist[1])
        self.put(side + "Hand", hand)
        for finger in ("Index", "Middle", "Ring", "Pinky"):
            for i in (1, 2, 3):
                self.put(f"{side}Hand{finger}{i}", hand @ rot("z", -m * curl * (i * .8 + (finger != "Index") * .3)))
        for i in (1, 2, 3):
            self.put(f"{side}HandThumb{i}", hand @ rot("y", m * 9 * i))

    def tracks(self, drop):
        """{bone: (move, [x, y, z, w])} in the engine's clip space: on top of the bone's bind pose."""
        s, out, world = self.s, {}, {}
        for bone in s.names:
            up = s.parent[bone]
            m = np.eye(4)
            if bone in self.turns:
                m[:3, :3] = self.turns[bone] @ s.rest[bone][:3, :3]
                m[:3, 3] = self.places[bone] - (0, drop, 0)
            else:
                m = world[up] @ s.bind[bone]
            world[bone] = m
            if bone not in self.turns:
                continue
            own = np.linalg.inv((world[up] if up else np.eye(4)) @ s.bind[bone]) @ m
            out[bone] = (own[:3, 3] if bone == "Hips" else np.zeros(3), quat(own[:3, :3]))
        return out


class Board:
    """`place` is the point under the deck's middle where the wheels stand."""

    def __init__(self, place, turned):
        self.place, self.turned = np.asarray(place, float), turned

    @staticmethod
    def deck(z):
        k = max(abs(z) - KICK_START, 0) / (LENGTH / 2 - KICK_START)
        return DECK_TOP + KICK_RISE * k * k

    LOW = [(x, 0., z) for x in (-WHEEL_X, WHEEL_X) for z in (-TRUCK_Z, TRUCK_Z)] + \
          [(0., DECK_BOTTOM + KICK_RISE, z) for z in (-LENGTH / 2, LENGTH / 2)]

    @classmethod
    def rolling(cls, turned, x=0., z=0.):
        """On the ground, turned about the axle that stays down."""
        nose_up = turned[1, 2]
        axle = np.array([0., 0., -np.sign(nose_up) * TRUCK_Z]) if abs(nose_up) > 1e-6 else np.zeros(3)
        place = np.array([x, 0., z]) + axle - turned @ axle
        place[1] = -min((turned @ p)[1] for p in np.array(cls.LOW))
        return cls(place, turned)

    def world(self, p):
        return self.place + self.turned @ np.asarray(p, float)

    def centre(self):
        return self.world((0, BOARD_CENTRE, 0))


class Shoe:
    """Points of the sole from the ankle at rest, for the left foot: the ball first."""
    ANKLE = .139
    BALL = np.array([.012, -.139, .140])
    SOLE = [BALL, (-.040, -.139, .15), (.062, -.139, .13), (.015, -.137, .235), (-.028, -.139, -.075), (.030, -.139, -.075), (-.03, -.139, .05), (.05, -.139, .05)]

    @classmethod
    def ankle(cls, side, turned, x, z, gap, floor):
        """The ankle, with the ball over (x, z) and the lowest point of the sole `gap` over the floor."""
        flip = np.array([SIDES[side], 1, 1])
        points = [turned @ (np.asarray(p, float) * flip) for p in cls.SOLE]
        at = np.array([x, 0., z]) - points[0] * (1, 0, 1)
        lift = -1e9
        for p in points:
            q = at + p
            ground = floor(q[0], q[2])
            if ground is not None:
                lift = max(lift, ground - p[1])
        at[1] = (lift if lift > -1e8 else floor(0, z) - points[0][1]) + gap
        return at
