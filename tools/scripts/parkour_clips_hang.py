"""The braced hang, and along the edge from it, for parkour_clips.py.

Usage: imported by parkour_clips.py (needs numpy, parkour_clips_rig.py, parkour_clips_hops.py, skate_clips_rig.py,
skate_clips_motion.py).
"""
import numpy as np

import parkour_clips_rig as climb
import skate_clips_rig as rig
from parkour_clips_hops import HANG_LEFT, HANG_RIGHT, ON
from skate_clips_motion import FPS, Curve


class Hang(climb.Climb):
    """A loop: he breathes, both hands on the edge and both feet on the wall. It starts as every edge clip does."""
    name, duration, loop = "parkour_braced_hang", 4., True
    limbs, own = ("Hand",), ("Hips", "Left foot", "Right foot")
    held = dict.fromkeys(("LeftHand", "RightHand", "LeftFoot", "RightFoot"), [(0, 4.)])

    def __init__(self, edge, shoes):
        super().__init__(edge, shoes)
        n = self.duration
        self.hips = Curve([(0, 0, 1.06, .05), (1.7, 0, 1.066, .046)], n)
        self.tip = Curve([(0, 0)])
        self.pelvis = Curve([(0, 0, 4, 0), (1.7, 0, 3, 0)], n)
        self.chest = Curve([(0, 0, 4, 0), (1.7, 0, 2, 0)], n)
        self.head = Curve([(0, 0, -8, 0), (1.9, 2, -6, 0)], n)
        self.feet = {side: [(0, 0, "wall", Curve([(0, *row)]))] for side, row in (("Left", HANG_LEFT), ("Right", HANG_RIGHT))}
        self.knees = {side: Curve([(0, m, .1, .58)]) for side, m in rig.SIDES.items()}
        self.hands = {side: [(0, 0, "edge", Curve([(0, *ON)]))] for side in rig.SIDES}
        self.elbows = {side: Curve([(0, .55, -1, -.35)]) for side in rig.SIDES}


class Shimmy(climb.Climb):
    """A loop to the right along the edge. The right hand and the left foot step together, then the other two. The hips
    go at one pace: the game's body has no sway of its own."""
    name, duration, loop = "parkour_braced_shimmy_right", 48 / FPS, True
    limbs, own = ("Hand",), Hang.own
    TRAVEL = -.56
    step = (TRAVEL, 0., 0.)
    # When each leaves its place and is at the next, in frames.
    MOVES = {"RightHand": (2, 22), "LeftFoot": (4, 23), "LeftHand": (26, 46), "RightFoot": (28, 47)}

    def __init__(self, edge, shoes):
        super().__init__(edge, shoes)
        n = self.duration
        self.held = {b: [(0, a / FPS), (c / FPS, n)] for b, (a, c) in self.MOVES.items()}
        self.hips = self.walked([(0, 0, 1.072, .05), (.2, self.pace(.2), 1.09, .045), (.4, self.pace(.4), 1.072, .05), (.6, self.pace(.6), 1.09, .045)])
        self.tip = Curve([(0, 0)])
        self.pelvis = Curve([(0, 0, 4, 0), (.2, 4, 2, 3), (.4, 0, 4, 0), (.6, -3, 2, -3)], n)
        self.chest = Curve([(0, 0, 4, 0), (.2, 6, 3, 4), (.4, 0, 4, 0), (.6, -4, 3, -3)], n)
        self.head = Curve([(0, 24, -8, 0), (.2, 34, -8, 0), (.6, 20, -6, 0)], n)
        self.feet = {side: [(0, 0, "wall", self.foot_rows(side, *row))] for side, row in (("Left", HANG_LEFT), ("Right", HANG_RIGHT))}
        self.knees = {side: Curve([(0, m, .1, .58)]) for side, m in rig.SIDES.items()}
        self.hands = {side: [(0, 0, "place", self.hand_rows(side))] for side in rig.SIDES}
        self.elbows = {side: Curve([(0, .55, -1, -.35)]) for side in rig.SIDES}

    def free(self, side, t):
        """The next place is never out of reach, and a hand that fell short of its path would go through the edge."""
        return 0.

    def pace(self, t):
        return self.TRAVEL * t / self.duration

    def walked(self, rows):
        """A loop that ends one step on."""
        n = self.duration
        return Curve([(t + k * n, x + k * self.TRAVEL, *rest) for k in (-1, 0, 1, 2) for t, x, *rest in rows])

    def start(self, bone, x):
        """Where a loop has it, so that the body is over the middle of its two places."""
        off, on = self.MOVES[bone]
        return x + self.TRAVEL * ((off + on) / 2 / FPS / self.duration - .5)

    def hand_rows(self, side):
        (x, y, z), (off, on) = self.edge.hand(side), (f / FPS for f in self.MOVES[side + "Hand"])
        x, turned = self.start(side + "Hand", x), ON[3:]
        return self.walked([(on - self.duration, x, y, z, *turned), (off, x, y, z, *turned),
                            ((off + on) / 2, x + self.TRAVEL / 2, y + .05, z - .02, 10, 24, 1, 9),
                            (on - .03, x + self.TRAVEL + .018, y + .012, z - .007, 12, 24, 1, 12)])

    def foot_rows(self, side, x, y, gap, heading, pitch, roll, toes):
        off, on = (f / FPS for f in self.MOVES[side + "Foot"])
        x, turned = self.start(side + "Foot", x), (heading, pitch, roll, toes)
        return self.walked([(on - self.duration, x, y, gap, *turned), (off, x, y, gap, *turned),
                            ((off + on) / 2, x + self.TRAVEL / 2, y + .04, .05, heading, pitch + 8, roll, 4)])

    def grip(self, side, t):
        x, y, z = self.edge.hand(side)
        gone = self.TRAVEL * (t > self.MOVES[side + "Hand"][0] / FPS + 1e-6)
        return np.array([self.start(side + "Hand", x) + gone, y, z])
