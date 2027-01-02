"""Grabs in the air, key by key: he pulls the board up under him and takes it by its edge. The units are those of
skate_clips_moves.py.

The names are those of a regular rider: the left hand is the front one. The mark `grab` is when the hand is there; the
rest is for as long as he can hold on.

Usage: imported by skate_clips.py (needs numpy, skate_clips_rig.py, skate_clips_motion.py, skate_clips_moves.py,
skate_clips_tricks.py).
"""
import numpy as np

import skate_clips_rig as rig
from skate_clips_motion import Curve, Move, ease
from skate_clips_moves import STILL
from skate_clips_tricks import LANDED_BACK, LANDED_FRONT

REACH, HOLD = .26, 1.6
DOWN = np.array([0., -1., 0.])


def grip(side, into, yaw=0., kick=0.):
    """The palm's frame with the fingers down and the palm turned `into` the board, at an end that rises by `kick`
    degrees to the nose."""
    face = rig.rot("y", yaw) @ np.array(into, float) * -rig.SIDES[side]
    return rig.rot("x", -kick) @ np.stack([face, np.cross(DOWN, face), DOWN], 1)


KICK = 20.
TOE_EDGE, HEEL_EDGE = (-.1, .088), (.1, .088)


class Grab(Move):
    """`UP` is how high he pulls the board, `TILT` its nose up, nose to the heel side and toe edge up, in degrees.
    `HANDS`: {side: (point of the edge, frame of the palm, way the elbow points)}, in the space of the board but for the
    elbow. `PAST` is how far beside the edge a hand comes down, in metres, `WIDE` how much wider it
    starts, and `THERE` the part of the reach after which it is over the edge."""
    duration = REACH + HOLD
    marks = {"grab": REACH}
    SLACK = .3
    PAST, WIDE, THERE = .055, .06, .72
    UP, TILT = .25, (0, 0, 0)
    FRONT, BACK = (0, .185, 0, 62, 0, 0, 0), (0, -.255, 0, 90, 0, -5, 0)
    KNEES = {"Left": STILL, "Right": STILL}
    HANDS = {}
    START = {
        "hips": (.06, .865, -.04), "pelvis": (78, 14, 0), "chest": (72, 25, 0), "head": (32, 31, 0),
        "Left": (.86, -.40, .23, .72, -.11, .65, 0, 20), "Right": (.88, -.34, .01, .77, -.03, .55, 0, 20)}

    def __init__(self):
        def held(start, row, *by):
            row, (a, b) = np.array(row, float), (np.array(d, float) for d in by)
            return Curve([(0, *start), (REACH * .68, *row), (REACH + .55, *(row + a)), (REACH + 1.1, *(row + b)), (self.duration, *row)])
        s = self.START
        self.hips = held(s["hips"], self.HIPS, (.004, -.007, .004), (-.003, .004, -.003))
        self.pelvis = held(s["pelvis"], self.PELVIS, (0, 1, 0), (0, 0, 1))
        self.chest = held(s["chest"], self.CHEST, (1, 1, 0), (0, -.5, 1))
        self.head = held(s["head"], self.HEAD, (1, 1, 0), (-1, 0, 0))
        self.arms = {side: held(s[side], getattr(self, side.upper()), (0, .05, .03, 0, .07, .03, 0, 1), (0, -.03, 0, 0, -.04, 0, 0, 0))
                     for side in rig.SIDES}
        self.tilt = held((0, 0, 0, 0), (self.UP, *self.TILT), (.004, .8, .5, -.5), (-.003, -.5, 0, .5))
        self.feet = {"Left": [(0, 0, "deck", Curve([(0, *LANDED_FRONT), (REACH * .68, *self.FRONT)]))],
                     "Right": [(0, 0, "deck", Curve([(0, *LANDED_BACK), (REACH * .68, *self.BACK)]))]}
        self.knees = {side: Curve([(0, *STILL), (REACH * .68, *self.KNEES[side])]) for side in rig.SIDES}

    def board(self, t):
        up, nose, yaw, toe = self.tilt(t)
        turned = rig.rot("y", yaw) @ rig.rot("x", -nose) @ rig.rot("z", -toe)
        middle = np.array([0., rig.DECK_TOP, 0.])
        return rig.Board(middle - turned @ middle + (0, up, 0), turned)

    def pose(self, body, t):
        board = super().pose(body, t)
        share = ease(t, 0, REACH * self.THERE)
        beside = self.PAST * (1 - ease(t, REACH * .7, REACH)) + self.WIDE * (1 - share)
        for side, (edge, palm, elbow) in self.HANDS.items():
            body.reach(side, board.world(edge), board.turned @ palm, np.array(elbow, float), share, self.arms[side](t)[7], beside)
        return board


FREE_LEFT, FREE_RIGHT = (.84, .10, -.42, .78, .40, -.20, 0, 20), (.84, .0, -.45, .80, .30, -.30, 0, 20)
MELON = {"Left": ((*HEEL_EDGE, .03), grip("Left", (-1, 0, 0)), (.9, .2, .5))}
INDY = {"Right": ((*TOE_EDGE, -.05), grip("Right", (1, 0, 0)), (-.5, .2, -.8))}


class Melon(Grab):
    """The front hand on the heel edge between his feet, past the outside of the front knee; the back arm up."""
    name, HANDS = "grab_melon", MELON
    HIPS, PELVIS, CHEST, HEAD = (.075, .782, -.065), (90, 65, 1), (34, 83, -36), (22, 46, 0)
    UP = .296
    LEFT, RIGHT = (.6, -.8, .0, .3, -.9, .2, 0, 20), FREE_RIGHT
    TILT = (4, 6, 6)


class Indy(Grab):
    """The back hand on the toe edge between his feet, in front of his knees; the front arm up and ahead."""
    name, HANDS = "grab_indy", INDY
    PAST = .1
    HIPS, PELVIS, CHEST, HEAD = (.11, .795, -.01), (73, 62, -4), (79, 96, 21), (22, 40, 0)
    UP = .302
    LEFT, RIGHT = FREE_LEFT, (.5, -.85, .2, .2, -.95, .2, 0, 20)
    TILT = (4, -4, -6)


class Double(Grab):
    """A hand on each edge."""
    name, HANDS = "grab_double", MELON | INDY
    HIPS, PELVIS, CHEST, HEAD = (.115, .805, -.05), (86, 64, 2), (44, 112, -7), (22, 48, 0)
    UP = .302
    LEFT, RIGHT = Melon.LEFT, Indy.RIGHT
    TILT = (2, 0, 0)


class Nosegrab(Grab):
    """The front hand over the nose, which comes up to it; the back arm behind for balance."""
    name = "grab_nose"
    HANDS = {"Left": ((.02, .1135, .4065), grip("Left", (0, 0, -1), 0, KICK), (.3, .4, .8))}
    HIPS, PELVIS, CHEST, HEAD = (.10, .825, -.025), (66, 46, 0), (44, 79, -6), (8, 34, 0)
    UP = .284
    LEFT, RIGHT = (.6, -.6, .5, .3, -.8, .5, 0, 20), FREE_RIGHT
    BACK = (0, -.235, 0, 90, 0, -5, 0)
    TILT = (12, 0, 0)


class Tailgrab(Grab):
    """The back hand behind him on the tail, which comes up to it; the front arm ahead."""
    name = "grab_tail"
    HANDS = {"Right": ((-.02, .1155, -.4045), grip("Right", (0, 0, 1), 0, -KICK), (.0, .5, -.8))}
    HIPS, PELVIS, CHEST, HEAD = (.105, .818, -.005), (88, 48, 2), (108, 78, 18), (40, 36, 0)
    UP = .278
    LEFT, RIGHT = FREE_LEFT, (.6, -.7, -.2, .3, -.9, -.1, 0, 20)
    TILT = (-10, 0, 0)


class Rocket(Grab):
    """Both hands side by side on the nose."""
    name = "grab_rocket"
    PAST, WIDE, THERE = .14, .06, .9
    HANDS = {"Left": ((.052, .1075, .396), grip("Left", (0, 0, -1), 28, KICK), (.7, .5, .3)),
             "Right": ((-.052, .1075, .396), grip("Right", (0, 0, -1), -28, KICK), (-.8, .5, .3))}
    HIPS, PELVIS, CHEST, HEAD = (.10, .836, -.06), (50, 53, -1), (14, 90, -3), (4, 38, 0)
    UP = .284
    LEFT, RIGHT = Nosegrab.LEFT, (.6, -.6, .5, .3, -.8, .5, 0, 20)
    FRONT = (0, .165, 0, 62, 0, 0, 0)
    TILT = (16, 0, 0)


MOVES = {m.name: m for m in (Melon, Indy, Double, Nosegrab, Tailgrab, Rocket)}
