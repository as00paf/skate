"""Hops from one edge to the next, up and beside, for parkour_clips.py.

Usage: imported by parkour_clips.py (needs numpy, parkour_clips_rig.py, skate_clips_rig.py, skate_clips_motion.py).
"""
import numpy as np

import parkour_clips_rig as climb
import skate_clips_rig as rig
from skate_clips_motion import FPS, Curve

ON = (0, 0, 0, 12, 16, 1, 13)
HANG_LEFT, HANG_RIGHT = (.14, .44, 16, -48, 0, 16), (-.16, .50, -20, -48, 0, 16)


class HopUp(climb.Climb):
    """From a hang to the hang on an edge 1.8 m above: the legs coil, both feet drive, he pulls the edge down to his chest,
    lets go and reaches over the next one, and the feet find the wall again."""
    name, duration = "parkour_hop_up", .5
    COILED, RIGHT_OFF, LEFT_OFF, OFF, CATCH = .085, 10 / FPS, 10 / FPS, .185, 24 / FPS
    marks = {"push": COILED, "off": OFF, "catch": CATCH}
    held = {"RightHand": [(0, RIGHT_OFF), (CATCH, duration)], "LeftHand": [(0, LEFT_OFF), (CATCH, duration)],
            "RightFoot": [(0, .15)], "LeftFoot": [(0, OFF)]}
    step = (0., 1.8, 0.)

    def __init__(self, edge, shoes):
        super().__init__(edge, shoes)
        end, up = self.duration, self.step[1]
        flown = lambda share: 1.43 + (up + 1.075 - 1.43) * share
        self.hips = Curve([(0, 0, 1.06, .05), (.045, 0, 1.064, 0), (self.COILED, 0, 1.095, -.045), (.12, 0, 1.165, -.06), (.15, 0, 1.27, -.07),
                           (self.OFF, 0, 1.43, -.07), (.22, 0, flown(.23), -.07), (.26, 0, flown(.49), -.06), (.30, 0, flown(.71), -.045),
                           (.34, 0, flown(.87), -.02), (.375, 0, flown(.96), .01), (self.CATCH, 0, flown(1), .03), (.44, 0, up + 1.10, .035),
                           (end, 0, up + 1.06, .05)])
        self.tip = Curve([(0, 0)])
        self.pelvis = Curve([(0, 0, 4, 0), (self.COILED, 4, -8, 2), (self.OFF, 3, 4, 0), (.3, -2, 2, 0), (self.CATCH, 0, -6, -1), (end, 0, 4, 0)])
        self.chest = Curve([(0, 0, 4, 0), (self.COILED, 2, 16, 0), (self.OFF, 3, 0, 0), (.3, -3, -6, 0), (self.CATCH, 0, 2, 0), (end, 0, 4, 0)])
        self.head = Curve([(0, 0, -8, 0), (self.COILED, 0, -34, 0), (self.OFF, 0, -40, 0), (.32, 0, -26, 0), (self.CATCH, 0, -14, 0), (end, 0, -8, 0)])
        coiled = {"Left": (.15, .64, 18, -50, 0, 12), "Right": (-.16, .80, -24, -50, 0, 12)}
        self.feet = {
            "Left": [(0, 0, "wall", Curve([(0, *HANG_LEFT), (.06, *coiled["Left"]), (.14, .15, .64, 18, -46, 0, 20), (self.OFF, .15, .64, 16, -14, 0, 38)])),
                     (.24, .055, "hips", Curve([(.18, .12, -.66, .10, 6, 36, 0, 10), (.26, .11, -.71, -.06, 4, 56, 0, 6), (.33, .13, -.60, -.06, 8, 30, 0, 0),
                                                (.42, .14, -.54, .0, 14, -34, 0, 8)])),
                     (.455, .09, "next wall", Curve([(0, *HANG_LEFT)]))],
            "Right": [(0, 0, "wall", Curve([(0, *HANG_RIGHT), (.065, *coiled["Right"]), (.12, -.16, .80, -24, -46, 0, 18), (.15, -.16, .80, -22, -36, 0, 26)])),
                      (.24, .09, "hips", Curve([(.15, -.15, -.42, .16, -14, -10, 0, 10), (.24, -.12, -.64, .04, -6, 40, 0, 4), (.33, -.16, -.48, .0, -14, 14, 0, 0),
                                                (.42, -.17, -.46, .02, -18, -40, 0, 10)])),
                      (.475, .09, "next wall", Curve([(0, *HANG_RIGHT)]))],
        }
        self.knees = {side: Curve([(0, m, .1, .58), (self.COILED, m * 1.15, .25, .45), (self.OFF, m * .6, .1, 1), (.28, m * .4, 0, 1), (.38, m, .1, .6)])
                      for side, m in rig.SIDES.items()}
        let_go = {"Left": self.LEFT_OFF, "Right": self.RIGHT_OFF}
        self.hands = {side: [
            (0, 0, "edge", Curve([(0, *ON), (t, *ON), (t + .05, .0, .10, -.16, 4, 46, 1, 18)])),
            (t + .085, .085, "chest", Curve([(t, .20, .12, .26, 4, 40, .8, 20), (.28, .17, .27, .24, 4, 66, .8, 18), (.36, .22, .40, .22, 8, 50, 1, 14)])),
            (self.CATCH, .085, "next edge", Curve([(.31, 0, .06, -.14, 8, 50, 1, 8), (.37, 0, .05, -.04, 10, 34, 1, 8), (self.CATCH, *ON)])),
        ] for side, t in let_go.items()}
        self.elbows = {side: Curve([(0, .55, -1, -.35), (self.OFF, .9, -.7, -.3), (.3, .8, -.8, .1), (self.CATCH, .55, -1, -.35)]) for side in rig.SIDES}

    def solids(self):
        """Two walls, one over the other, with the lower edge in the gap."""
        low = self.edge.middle[1]
        return [(low - 3, low), (low + .22, low + self.step[1])]


class HopBeside(climb.Climb):
    """To the right, 1.2 m along the edge or over a gap in it: he looks there, the left foot drives, the right hand leads and
    catches first, the legs trail and swing through before the feet find the wall again."""
    name, duration = "parkour_hop_beside_right", .5
    COILED, RIGHT_OFF, LEFT_OFF, OFF, CATCH, LEFT_ON = .08, 6 / FPS, 8 / FPS, .17, 21 / FPS, 24 / FPS
    marks = {"push": COILED, "off": OFF, "catch": CATCH}
    held = {"RightHand": [(0, RIGHT_OFF), (CATCH, duration)], "LeftHand": [(0, LEFT_OFF), (LEFT_ON, duration)],
            "RightFoot": [(0, .12)], "LeftFoot": [(0, OFF)]}
    step = (-1.2, 0., 0.)

    def __init__(self, edge, shoes):
        super().__init__(edge, shoes)
        end, far = self.duration, self.step[0]
        self.hips = Curve([(0, 0, 1.06, .05), (self.COILED, .0, 1.09, -.015), (.11, -.045, 1.12, -.03), (self.LEFT_OFF, -.13, 1.16, -.04),
                           (self.OFF, -.29, 1.215, -.055), (.21, -.49, 1.255, -.06), (.25, -.69, 1.265, -.055), (.30, -.92, 1.235, -.03),
                           (self.CATCH, -1.07, 1.175, .0), (self.LEFT_ON, far - .01, 1.10, .025), (.44, far - .035, 1.07, .04), (end, far, 1.06, .05)])
        self.tip = Curve([(0, 0)])
        self.pelvis = Curve([(0, 0, 4, 0), (self.COILED, 4, -8, -6), (self.OFF, 14, 2, 12), (.25, 14, 2, 16), (self.CATCH, 2, -2, 0), (.42, -4, -6, -7), (end, 0, 4, 0)])
        self.chest = Curve([(0, 0, 4, 0), (self.COILED, 3, 15, 0), (self.OFF, 18, 4, 14), (.25, 14, 2, 10), (self.CATCH, 4, 4, 0), (.42, -2, 4, -3), (end, 0, 4, 0)])
        self.head = Curve([(0, 0, -8, 0), (self.COILED, 50, -2, 0), (self.OFF, 56, 2, 4), (.27, 34, -4, 2), (self.CATCH, 12, -10, 0), (end, 0, -8, 0)])
        self.feet = {
            "Left": [(0, 0, "wall", Curve([(0, *HANG_LEFT), (.055, .16, .60, 10, -50, 4, 12), (.12, .16, .60, 6, -46, 8, 20), (self.OFF, .16, .60, 0, -16, 14, 36)])),
                     (.24, .07, "hips", Curve([(.17, .30, -.66, .08, 0, 36, 10, 8), (.24, .32, -.64, -.03, 0, 44, 8, 4), (.32, .20, -.60, -.05, 6, 16, 4, 0),
                                               (.40, .10, -.56, -.01, 12, -34, 0, 8)])),
                     (.465, .09, "next wall", Curve([(0, *HANG_LEFT)]))],
            "Right": [(0, 0, "wall", Curve([(0, *HANG_RIGHT), (.06, -.18, .74, -26, -50, 0, 12), (.12, -.18, .74, -26, -42, 0, 22)])),
                      (.21, .09, "hips", Curve([(.12, -.18, -.42, .18, -16, -10, 0, 10), (.21, .0, -.52, .06, -8, 30, 8, 4), (.29, -.06, -.52, .05, -12, 14, 4, 0),
                                                (.38, -.22, -.50, .02, -18, -36, -4, 8)])),
                      (.44, .09, "next wall", Curve([(0, *HANG_RIGHT)]))],
        }
        self.knees = {"Left": Curve([(0, 1, .1, .58), (self.COILED, 1.15, .2, .45), (self.OFF, .55, .1, 1), (.26, .35, 0, 1), (.36, .9, .1, .7), (.42, 1, .1, .58)]),
                      "Right": Curve([(0, -1, .1, .58), (self.COILED, -1.15, .2, .45), (self.OFF, -.8, .2, .8), (.26, -.55, .1, 1), (.36, -1, .1, .58)])}
        leaves = lambda t, x: Curve([(0, *ON), (t, *ON), (t + .05, x, .09, -.12, 4, 40, 1, 16)])
        lands = lambda x, t: Curve([(t - .09, x, .09, -.10, 8, 40, 1, 9), (t - .03, x * .2, .05, -.03, 10, 30, 1, 9), (t, *ON)])
        self.hands = {
            "Right": [(0, 0, "edge", leaves(self.RIGHT_OFF, .08)),
                      (.19, .085, "chest", Curve([(.1, .24, .30, .24, 0, 44, 1, 16), (.20, .30, .30, .22, -6, 46, 1, 16), (.30, .34, .32, .26, 0, 44, 1, 12)])),
                      (self.CATCH, .10, "next edge", lands(-.05, self.CATCH))],
            "Left": [(0, 0, "edge", leaves(self.LEFT_OFF, -.06)),
                     (.235, .10, "chest", Curve([(.135, .26, .22, .22, 10, 40, .9, 18), (.235, .22, .22, .20, 12, 56, .8, 20), (.33, .21, .32, .22, 12, 48, 1, 14)])),
                     (self.LEFT_ON, .10, "next edge", lands(.05, self.LEFT_ON))],
        }
        self.elbows = {side: Curve([(0, .55, -1, -.35), (self.OFF, .8, -.8, -.3), (self.CATCH, .55, -1, -.35)]) for side in rig.SIDES}


class Mirrored(climb.Climb):
    """Another move, the other way round."""

    def __init__(self, move, name):
        super().__init__(move.edge, move.shoes)
        swap = lambda bone: bone.replace("Left", "Right") if "Left" in bone else bone.replace("Right", "Left")
        self.move, self.name, self.duration, self.marks, self.swap = move, name, move.duration, move.marks, swap
        self.held, self.step = {swap(b): t for b, t in move.held.items()}, np.multiply(move.step, (-1, 1, 1))

    def solids(self):
        return self.move.solids()

    def hips(self, t):
        return self.move.hips(t) * (-1, 1, 1)

    def pose(self, body, t):
        other, flip = rig.Body(body.s), np.diag([-1., 1., 1.])
        board = self.move.pose(other, t)
        for bone in other.turns:
            body.put(bone, flip @ other.turns[self.swap(bone)] @ flip, self.hips(t) if bone == "Hips" else None)
        body.short, self.missing = other.short, {self.swap(b): v for b, v in self.move.missing.items()}
        return board
