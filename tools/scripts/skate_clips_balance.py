"""Manuals and grinds, key by key: he balances on two wheels, on a truck or on the middle of the deck. The units are
those of skate_clips_moves.py.

On a rail the game lowers the board and him together until the trucks or the deck touch it, so the clips have the board
at the height it rolls at.

Usage: imported by skate_clips.py (needs numpy, skate_clips_rig.py, skate_clips_motion.py, skate_clips_moves.py).
"""
import numpy as np

import skate_clips_rig as rig
from skate_clips_motion import Curve
from skate_clips_moves import STILL, Ride

AXLE = .03


class Balance(Ride):
    """A loop round one pose. `TIPS` is how far the nose is up (degrees), `ROCK` the small corrections of the board and
    `GIVE` how the body answers them: (time, share) rows, where 1 is the nose at its highest. `FALL` is -1 to 1 for a
    manual that is about to end with all wheels down, or with the end of the board on the ground."""
    duration = 2.8
    PIVOT, LIFT = (0, AXLE, 0), 0
    TIPS, ROLLS, FALL = 0, 0, 0
    ROCK, SPREAD = 2., 0
    GIVE = [(0, 0), (.35, .8), (.8, -.55), (1.2, .35), (1.65, -.9), (2.15, .6), (2.5, -.2)]
    FRONT, BACK = (-.005, .17, 0, 66, 0, 0, 0), (-.005, -.265, 0, 92, 0, -5, 0)
    HIPS_GIVE, PELVIS_GIVE, CHEST_GIVE, HEAD_GIVE = (0, -.006, -.012), (0, 1, 1), (-2, 1, -3), (1, 0, 1)
    LEFT_GIVE, RIGHT_GIVE = (0, .07, .03, 0, .09, .02, 0, 1), (0, -.06, .02, 0, -.08, .02, 0, 1)
    HIPS_FALL, PELVIS_FALL, CHEST_FALL = (0, 0, 0), (0, 0, 0), (0, 0, 0)
    LEFT_FALL, RIGHT_FALL = (0,) * 8, (0,) * 8

    def __init__(self):
        n = self.duration
        self.give = Curve(self.GIVE, n)
        rocks = lambda row, by, fall=None: self.rocking(row, by, fall)
        self.hips = rocks(self.HIPS, self.HIPS_GIVE, self.HIPS_FALL)
        self.pelvis = rocks(self.PELVIS, self.PELVIS_GIVE, self.PELVIS_FALL)
        self.chest = rocks(self.CHEST, self.CHEST_GIVE, self.CHEST_FALL)
        self.head = rocks(self.HEAD, self.HEAD_GIVE)
        self.feet = {"Left": [(0, 0, "deck", Curve([(0, *self.FRONT)]))], "Right": [(0, 0, "deck", Curve([(0, *self.BACK)]))]}
        self.knees = {side: Curve([(0, *STILL)]) for side in rig.SIDES}
        self.arms = {"Left": rocks(self.LEFT, self.LEFT_GIVE, self.LEFT_FALL), "Right": rocks(self.RIGHT, self.RIGHT_GIVE, self.RIGHT_FALL)}

    def rocking(self, row, by, fall):
        """The body answers a little after the board."""
        fall = np.zeros(len(row)) if fall is None else np.array(fall) * self.FALL
        return lambda t, row=np.array(row, float) + fall, by=np.array(by): row + by * self.give((t - .07) % self.duration)[0]

    def board(self, t):
        tips = self.TIPS + self.FALL * self.SPREAD + self.ROCK * self.give(t)[0]
        turned = rig.rot("x", -tips) @ rig.rot("z", self.ROLLS)
        pivot = np.array(self.PIVOT, float)
        return rig.Board(pivot - turned @ pivot + (0, self.LIFT, 0), turned)


class Manual(Balance):
    """On the back wheels: the hips go back over them, the front leg is long and the front arm reaches ahead."""
    name, TIPS, SPREAD, ROCK = "manual", 15, 8, 1.8
    PIVOT = (0, AXLE, -rig.TRUCK_Z)
    FRONT, BACK = (-.005, .185, 0, 60, 0, 0, 0), (-.005, -.29, 0, 90, 0, -4, 0)
    HIPS, PELVIS, CHEST, HEAD = (.10, .825, -.205), (66, 17, 7), (50, 22, 9), (4, 7, 2)
    LEFT, RIGHT = (.78, -.42, .44, .62, -.06, .80, 0, 22), (.80, -.56, -.26, .72, -.22, .36, 0, 22)
    HIPS_FALL, PELVIS_FALL, CHEST_FALL = (-.005, .01, -.035), (0, 3, 2), (-4, 8, -12)
    LEFT_FALL, RIGHT_FALL = (-.05, .22, .20, 0, .30, .10, 0, 0), (-.05, .28, .20, 0, .34, .15, 0, 0)


class NoseManual(Balance):
    """On the front wheels: low over the front knee with the chest past the nose, the back leg long, the arms back."""
    name, TIPS, SPREAD, ROCK = "nose_manual", -14, -7, 1.8
    PIVOT = (0, AXLE, rig.TRUCK_Z)
    FRONT, BACK = (-.005, .235, 0, 58, 0, 0, 0), (-.005, -.255, 0, 88, 0, -5, 0)
    HIPS, PELVIS, CHEST, HEAD = (.105, .80, .135), (62, 26, -9), (40, 38, -12), (2, 12, -2)
    LEFT, RIGHT = (.78, -.58, .02, .60, -.38, .66, 2, 22), (.72, -.34, -.58, .78, -.02, -.10, 0, 22)
    HIPS_GIVE, CHEST_GIVE = (0, -.005, -.012), (2, -2, 3)
    HIPS_FALL, PELVIS_FALL, CHEST_FALL = (0, -.005, .03), (0, 2, -2), (-4, 9, -8)
    LEFT_FALL, RIGHT_FALL = (0, .12, .10, 0, .16, .1, 0, 0), (0, .16, -.05, 0, .22, -.05, 0, 0)


class FiftyFifty(Balance):
    """On both trucks: low and square over the board, arms half out."""
    name, ROCK = "grind", .5
    HIPS, PELVIS, CHEST, HEAD = (.135, .725, -.03), (74, 25, 0), (58, 36, 0), (6, 10, 0)
    FRONT, BACK = (-.005, .18, 0, 64, 0, 0, 0), (-.005, -.27, 0, 92, 0, -5, 0)
    LEFT, RIGHT = (.74, -.60, .30, .56, -.26, .78, 2, 22), (.76, -.62, -.08, .62, -.36, .60, 2, 22)
    HIPS_GIVE, CHEST_GIVE = (.008, -.010, -.010), (-3, 2, -3)


class FiveO(Balance):
    """On the back truck: he sits over it with the nose up, lower than in a manual."""
    name, TIPS, ROCK = "five_o", 15, 1.5
    PIVOT = (0, AXLE, -rig.TRUCK_Z)
    FRONT, BACK = (-.005, .19, 0, 60, 0, 0, 0), (-.005, -.305, 0, 90, 0, -4, 0)
    HIPS, PELVIS, CHEST, HEAD = (.14, .70, -.20), (68, 27, 6), (48, 37, 2), (4, 11, 0)
    LEFT, RIGHT = (.70, -.58, .44, .50, -.22, .84, 2, 22), (.82, -.44, -.34, .76, -.10, .28, 0, 22)


class Nosegrind(Balance):
    """On the front truck: the front knee is bent deep over it and the tail is up behind him."""
    name, TIPS, ROCK = "nosegrind", -15, 1.5
    PIVOT = (0, AXLE, rig.TRUCK_Z)
    FRONT, BACK = (-.005, .23, 0, 60, 0, 0, 0), (-.005, -.25, 0, 88, 0, -5, 0)
    HIPS, PELVIS, CHEST, HEAD = (.14, .695, .13), (64, 32, -10), (42, 46, -10), (2, 16, 0)
    LEFT, RIGHT = (.78, -.56, .12, .62, -.32, .70, 2, 22), (.80, -.28, -.50, .80, .02, .08, 0, 22)
    HIPS_GIVE, CHEST_GIVE = (0, -.006, -.010), (2, -2, 3)


class Boardslide(Balance):
    """Across the rail, which is under the middle of the deck, going the way his chest looks: knees deep, hips a little
    behind, arms wide. `LIFT` is what the game cannot lower them."""
    name, ROCK, ROLLS = "boardslide", 1.6, -2
    PIVOT, LIFT = (0, rig.DECK_BOTTOM, 0), -.004
    FRONT, BACK = (-.005, .205, 0, 76, 0, 0, 0), (-.005, -.255, 0, 96, 0, -3, 0)
    HIPS, PELVIS, CHEST, HEAD = (.185, .675, -.02), (88, 30, 0), (88, 42, 0), (88, 12, 0)
    LEFT, RIGHT = (.84, -.48, .22, .66, -.10, .74, 0, 21), (.82, -.50, .16, .70, -.16, .68, 0, 21)
    HIPS_GIVE, CHEST_GIVE = (0, -.008, -.014), (0, 1, 4)
    LEFT_GIVE, RIGHT_GIVE = (0, -.12, 0, 0, -.14, 0, 0, 0), (0, .12, 0, 0, .14, 0, 0, 0)


class BoardslideBack(Boardslide):
    """Across the rail with his back first: he looks over the front shoulder."""
    name, ROLLS = "boardslide_back", 2
    HIPS, PELVIS, CHEST, HEAD = (.12, .69, -.02), (70, 27, 0), (30, 33, 2), (-48, 8, 0)
    LEFT, RIGHT = (.86, -.48, .0, .78, -.22, .48, 0, 21), (.78, -.52, .26, .60, -.18, .76, 0, 21)


def falling(move, name, fall):
    """The pose of `move` that the balance blends in."""
    return type(move.__name__ + name.title(), (move,), {"name": f"{move.name}_{name}", "FALL": fall})


MOVES = {m.name: m for m in (Manual, NoseManual, FiftyFifty, FiveO, Nosegrind, Boardslide, BoardslideBack)}
MOVES |= {m.name: m for m in (falling(k, n, f) for k in (Manual, NoseManual) for n, f in (("flat", -1), ("steep", 1)))}
