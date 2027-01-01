"""From standing at an edge to hanging under it, and onto a ladder, for parkour_clips.py.

Usage: imported by parkour_clips.py (needs numpy, parkour_clips_rig.py, parkour_clips_hops.py, skate_clips_rig.py,
skate_clips_motion.py).
"""
import numpy as np

import parkour_clips_rig as climb
import skate_clips_rig as rig
from parkour_clips_hops import HANG_LEFT, HANG_RIGHT, ON
from skate_clips_motion import FPS, Curve


class OverTheEdge(climb.Climb):
    """Made as the hang sees it: the wall ahead, he stands on top of it with his back to it. He squats and turns to his
    right on the left foot, puts both hands on the edge with the hips out over the drop, takes the left foot off and then
    the right, and lowers himself on his arms."""
    duration = .8
    HOLD, LEFT_OFF, RIGHT_OFF, DOWN = 22 / FPS, .36, .395, .76
    marks = {"hold": HOLD, "down": DOWN}
    held = {"LeftHand": [(HOLD, duration)], "RightHand": [(HOLD, duration)], "LeftFoot": [(0, .03), (.16, LEFT_OFF)],
            "RightFoot": [(0, .12), (.27, RIGHT_OFF)]}
    BEFORE = .35

    def __init__(self, edge, shoes):
        super().__init__(edge, shoes)
        end = self.duration
        self.hips = Curve([(0, 0, 2.962, .65), (.1, .01, 2.83, .55), (.2, .01, 2.53, .31), (.3, 0, 2.32, .0), (.36, 0, 2.23, -.12),
                           (.42, 0, 2.11, -.20), (.48, 0, 1.94, -.245), (.54, 0, 1.71, -.23), (.6, 0, 1.42, -.15), (.68, 0, 1.15, -.02), (.74, 0, 1.06, .03), (end, 0, 1.06, .05)])
        self.tip = Curve([(0, 0)])
        self.pelvis = Curve([(0, 180, 2, 0), (.1, 222, 14, 0), (.2, 298, 28, 0), (.3, 352, 38, 0), (.4, 360, 34, 0), (.5, 360, 10, 0), (.6, 360, -6, 0),
                             (.72, 360, 0, 0), (end, 360, 4, 0)])
        self.chest = Curve([(0, 180, 4, 0), (.1, 216, 22, 0), (.2, 288, 50, 0), (.3, 348, 76, 0), (.38, 360, 76, 0), (.5, 360, 34, 0), (.6, 360, 14, 0),
                            (.72, 360, 6, 0), (end, 360, 4, 0)])
        self.head = Curve([(0, 180, 24, 0), (.08, 236, 40, 0), (.18, 318, 54, 0), (.3, 358, 50, 0), (.42, 360, 36, 0), (.6, 360, 4, 0), (end, 360, -8, 0)])
        left_up, right_up = (.14, .385, 0, 372, 34, 0, -34), (-.14, .385, 0, 348, 36, 0, -36)
        self.feet = {
            "Left": [(0, 0, "top", Curve([(0, -.11, .535, 0, 180, 0, 0, 0), (.03, -.11, .535, 0, 180, 0, 0, 0), (.095, .0, .47, .06, 262, 14, 0, -6),
                                          (.16, .14, .385, 0, 360, 24, 0, -24), (.3, *left_up)])),
                     (.41, .055, "hips", Curve([(.36, .12, .01, .42, 8, 40, 0, -34), (.40, .13, .05, .29, 8, 56, 0, -14), (.435, .145, -.07, .215, 8, 64, 0, 0), (.48, .15, -.34, .23, 8, 56, 0, 0), (.55, .14, -.56, .18, 8, 30, 0, 0),
                                               (.66, .14, -.58, .02, 12, -30, 0, 8)]))],
            "Right": [(0, 0, "top", Curve([(0, .11, .535, 0, 180, 0, 0, 0), (.12, .11, .535, 0, 214, 16, 0, -16), (.195, .0, .49, .07, 282, 24, 0, -10),
                                           (.27, -.14, .385, 0, 346, 28, 0, -28), (.35, *right_up)])),
                      (.445, .06, "hips", Curve([(.395, -.12, .08, .43, -8, 40, 0, -34), (.435, -.135, .12, .27, -8, 56, 0, -14), (.47, -.15, -.03, .225, -8, 64, 0, 0), (.515, -.15, -.32, .23, -8, 56, 0, 0), (.58, -.15, -.54, .15, -10, 20, 0, 0),
                                                (.68, -.15, -.52, .02, -16, -34, 0, 8)]))],
        }
        self.knees = {side: Curve([(0, m * .1, 0, 1), (.15, m * .5, .1, 1), (.3, m * .9, .3, .8), (.42, m * .6, .8, .4), (.5, m * .5, .6, .8), (.58, m * .5, .1, 1), (.68, m, .1, .58)])
                      for side, m in rig.SIDES.items()}
        side_by = (.27, -.47, .06, 0, -74, .5, 20)
        self.hands = {side: [
            (0, 0, "chest", Curve([(0, *side_by), (.06, .28, -.44, .12, 0, -66, .5, 20), (.2, .26, -.34, .30, 4, -30, .7, 16), (.33, .25, -.40, .30, 8, 0, 1, 12)])),
            (self.HOLD, .15, "edge", Curve([(.2, 0, .12, .02, 8, 10, 1, 8), (.29, 0, .05, 0, 10, 14, 1, 10), (self.HOLD, *ON)])),
        ] for side in rig.SIDES}
        self.elbows = {side: Curve([(0, .5, -.3, -1), (.2, .8, -.4, -.5), (self.HOLD, 1, -.1, -.3), (.5, .9, -.5, -.5), (.68, .55, -1, -.35)]) for side in rig.SIDES}

    def solids(self):
        return [(-9., self.edge.middle[1], self.edge.wall)]

    def boxes(self):
        (low, high), = super().boxes()
        return [(low, (*high[:2], self.edge.wall + 1.1))]


class ToHang(OverTheEdge):
    def __init__(self, edge, shoes):
        super().__init__(edge, shoes)
        self.feet["Left"].append((.745, .1, "wall", Curve([(0, *HANG_LEFT)])))
        self.feet["Right"].append((.765, .1, "wall", Curve([(0, *HANG_RIGHT)])))


class ToLadder(OverTheEdge):
    """Ends as the ladder clip starts, 0.16 m higher than a hang: the hands go from the edge to the rungs, one by one."""
    UP = .16
    LEFT_OVER, RIGHT_OVER = (32 / FPS, 40 / FPS), (37 / FPS, 45 / FPS)
    held = {**OverTheEdge.held, "LeftHand": [(OverTheEdge.HOLD, LEFT_OVER[0]), (LEFT_OVER[1], .8)],
            "RightHand": [(OverTheEdge.HOLD, RIGHT_OVER[0]), (RIGHT_OVER[1], .8)]}

    def __init__(self, edge, shoes):
        super().__init__(edge, shoes)
        up, end = self.UP + edge.middle[1] - 2, self.duration
        self.rungs = {"Left": np.array([.15, 1.59 + up, edge.wall - .01]), "Right": np.array([-.15, 1.39 + up, edge.wall])}
        ending = lambda curve, *rows: Curve([tuple(r) for r in np.c_[curve.t, curve.v] if r[0] < .59] + list(rows))
        self.hips = ending(self.hips, (.6, 0, 1.42, -.12), (.68, 0, 1.20, -.05), (.75, 0, .975 + up, -.01), (end, 0, .967 + up, -.006))
        self.pelvis = ending(self.pelvis, (.6, 360, -6, 0), (.7, 358, -12, 1), (end, 357, -15, 2))
        self.chest = ending(self.chest, (.6, 360, 14, 0), (.7, 362, 6, 3), (end, 363, 3, 4))
        self.head = ending(self.head, (.6, 360, 6, 0), (end, 361, 5, 5))
        self.elbows = {side: ending(self.elbows[side], (.66, *there), (end, *there)) for side, there in (("Left", (1, -.25, -.1)), ("Right", (.5, -1, -.1)))}
        for side, (off, on) in (("Left", self.LEFT_OVER), ("Right", self.RIGHT_OVER)):
            x, y, z = self.rungs[side]
            m = rig.SIDES[side]
            hand = lambda t, out, rise: (t, x + m * .02 * (out > 0), y + rise, z - out, 14, 24, 1, 40)
            self.hands[side].append((on, on - off, "place", Curve([hand(off, .16, .16), hand(on - .04, .08, .06), hand(on, 0, 0)])))
        self.feet["Left"].append((.70, .12, "wall", Curve([(0, -.07, .27 + up, -.05, 6, -24, 0, 6)])))
        self.feet["Right"].append((.77, .12, "wall", Curve([(0, -.11, .47 + up, -.05, -8, -24, 0, 6)])))
        self.knees = {side: ending(c, (.7, rig.SIDES[side] * .55, .1, 1)) for side, c in self.knees.items()}

    def grip(self, side, t):
        return super().grip(side, 0) if t <= dict(Left=self.LEFT_OVER, Right=self.RIGHT_OVER)[side][0] + 1e-9 else self.rungs[side]

    def solids(self):
        """The platform behind the ladder."""
        return [(-9., self.edge.middle[1], self.edge.wall + .1)]

    def boxes(self):
        top, wall = self.edge.middle[1], self.edge.wall
        rails = [((x - .025, top - 2.2, wall + .02), (x + .025, top, wall + .08)) for x in (-.3, .3)]
        rungs = [((-.3, top - y - .02, wall + .02), (.3, top - y + .02, wall + .07)) for y in np.arange(.25, 2.2, .2)]
        return [((-.9, top - 2.2, wall + .5), (.9, top, wall + 1.1)), ((-.9, top - .1, wall + .1), (.9, top, wall + .5)), *rails, *rungs]


class GetDown(climb.Wrapped):
    """Turned about, so he starts at the origin and faces the drop, as every clip starts: the edge is ahead."""

    def __init__(self, move, name):
        half = np.diag([-1., 1., -1.])
        start = np.array([0, move.edge.middle[1], move.edge.wall + move.BEFORE])
        super().__init__(move, name, half, -half @ start)
        self.shown = move
