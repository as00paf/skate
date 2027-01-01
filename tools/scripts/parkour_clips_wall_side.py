"""Sideways along a climbing wall, for parkour_clips.py.

Usage: imported by parkour_clips.py (needs numpy, parkour_clips_rig.py, skate_clips_rig.py, skate_clips_motion.py).
"""
import numpy as np

import parkour_clips_rig as climb
import skate_clips_rig as rig
from skate_clips_motion import FPS, Curve


class WallSide(climb.Climb):
    """A loop to the right at 0.6 m/s. The right hand leads, then the right foot, the left hand and the left foot follow;
    three of the four always hold. He looks where he goes and sways to the side that holds."""
    name, duration, loop = "parkour_wall_side_right", 50 / FPS, True
    TRAVEL = -.5
    step = (TRAVEL, 0., 0.)
    limbs = ("Hand", "Foot")
    # When each leaves the wall and is back on it, in frames.
    MOVES = {"RightHand": (1, 13), "RightFoot": (14, 25), "LeftHand": (26, 38), "LeftFoot": (38, 49)}
    GAP = .05

    def __init__(self, edge, shoes):
        super().__init__(edge, shoes)
        n = self.duration
        # Where each is at the start; the hips go from 0 to TRAVEL.
        self.home = {"RightHand": (-.185, 1.775), "LeftHand": (.235, 1.72), "RightFoot": (-.10, .56), "LeftFoot": (.235, .45)}
        self.held = {b: [(0, a / FPS), (c / FPS, n)] for b, (a, c) in self.MOVES.items()}
        self.hips = self.walked([(0, 0, 1.0, .0), (.15, -.075, 1.005, .012), (.25, -.15, 1.0, .018), (.36, -.215, .992, .004), (.48, -.29, .992, .0), (.62, -.37, 1.0, -.005)])
        self.tip = Curve([(0, 0)])
        self.pelvis = Curve([(0, 2, 2, 2), (.2, 8, 0, 3), (.42, 2, 2, -3), (.65, -4, 1, -2)], n)
        self.chest = Curve([(0, 4, 6, 1), (.16, 12, 4, 5), (.42, 2, 6, -1), (.6, -6, 5, -4)], n)
        self.head = Curve([(0, 26, -12, 0), (.18, 40, -14, 0), (.5, 24, -4, 0), (.68, 20, -6, 0)], n)
        self.feet = {side: [(0, 0, "wall", self.foot_rows(side, *turned))] for side, turned in (("Left", (26, -40, 0, 10)), ("Right", (-30, -40, 0, 10)))}
        self.knees = {"Left": Curve([(0, 1, .15, .55), (.5, .9, .2, .6)], n), "Right": Curve([(0, -1, .15, .55), (.35, -1, .3, .5)], n)}
        self.hands = {side: [(0, 0, "wall", self.hand_rows(side))] for side in rig.SIDES}
        self.elbows = {side: Curve([(0, .8, -1, -.45)]) for side in rig.SIDES}

    def walked(self, rows):
        """A loop that ends one step on."""
        n = self.duration
        return Curve([(t + k * n, x + k * self.TRAVEL, *rest) for k in (-1, 0, 1, 2) for t, x, *rest in rows])

    def hand_rows(self, side):
        (x, y), (off, on) = self.home[side + "Hand"], (f / FPS for f in self.MOVES[side + "Hand"])
        half, tilt, holds, lifts = x + self.TRAVEL * .55, 8, (10, 1, 34), (-4, 1, 16)
        return self.walked([(on - self.duration, x, y, self.GAP, tilt, *holds), (off, x, y, self.GAP, tilt, *holds),
                            ((off + on) / 2, half, y + .05, self.GAP + .06, tilt, *lifts)])

    def foot_rows(self, side, heading, pitch, roll, toes):
        (x, y), (off, on) = self.home[side + "Foot"], (f / FPS for f in self.MOVES[side + "Foot"])
        on_it = (x, y, 0, heading, pitch, roll, toes)
        return self.walked([(on - self.duration, *on_it), (off, *on_it),
                            ((off + on) / 2, x + self.TRAVEL * .5, y + .05, .07, heading * .7, pitch + 16, roll, 0)])

    def grip(self, side, t):
        x, y = self.home[side + "Hand"]
        return np.array([x + self.TRAVEL * (t > self.MOVES[side + "Hand"][0] / FPS + 1e-6), y, self.edge.wall - self.GAP])

    def solids(self):
        return [(-9., 9., self.edge.wall)]
