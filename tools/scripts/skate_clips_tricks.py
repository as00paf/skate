"""The tricks, key by key: one crouch and one landing for all, and the flight of each. The units are those of
skate_clips_moves.py.

Usage: imported by skate_clips.py (needs numpy, skate_clips_rig.py, skate_clips_motion.py, skate_clips_moves.py).
"""
import numpy as np

import skate_clips_rig as rig
from skate_clips_motion import Curve, Move
from skate_clips_moves import RIDE_BACK, RIDE_FRONT, STILL, Ride, RideLow

P, SPEED, GRAVITY = .33, 3.889, 9.81
AIR = 2 * SPEED / GRAVITY
L = P + AIR
END = L + .55
LANDED_FRONT, LANDED_BACK = (0, .185, 0, 62, 0, 0, 0), (0, -.255, 0, 90, 0, -5, 0)

# Where the feet stand at the end of every trick.
SETTLE_FRONT = [(L, *LANDED_FRONT), (L + .3, *LANDED_FRONT), (END - .1, 0, .175, .008, 62, 2, 0, -3), (END, *RIDE_FRONT)]
SETTLE_BACK = [(L - .02, 0, -.255, 0, 90, 3, -5, 0), (L + .02, *LANDED_BACK), (END, *RIDE_BACK)]


class Trick(Move):
    """Crouch where the feet stand, pop off the tail, fly, land with bent knees. Each trick gives its `fly_` rows between
    the pop and the landing, the turns of the board (pitch, yaw, roll) and how high its middle is over the jump.
    It starts and ends in the pose of `STANCE`."""
    duration = END
    STANCE = Ride
    marks = {"crouch": .21, "snap": P - .04, "pop": P, "flick": P + .13, "catch": P + .47, "land": L}
    YAW, ROLL = 0, 0

    fly_hips = [
        (P + .03, .05, 1.042, -.08), (P + .1, .035, 1.235, -.055), (P + .2, .05, 1.42, -.03), (P + .3, .06, 1.495, -.02),
        (P + .37, .06, 1.505, -.02), (P + .46, .055, 1.47, -.025), (P + .55, .045, 1.385, -.03), (P + .65, .035, 1.245, -.035),
        (P + .73, .035, 1.06, -.04)]
    fly_pelvis = [(P + .15, 74, 4, 0), (P + .35, 76, 14, 0), (P + .5, 80, 15, 0)]
    fly_chest = [(P + .12, 66, 10, 6), (P + .35, 70, 34, 2), (P + .5, 74, 33, 0)]
    fly_head = [(P + .2, 46, 44, 0), (P + .5, 44, 44, 0)]
    fly_left = [
        (P + .08, .88, -.12, .36, .62, .42, .66, -6, 12), (P + .2, .92, -.10, .26, .80, .20, .55, -8, 14),
        (P + .36, .88, -.38, .22, .74, -.12, .62, -4, 18), (P + .5, .78, -.62, .15, .66, -.42, .6, 0, 22)]
    fly_right = [
        (P + .08, .92, .14, -.05, .55, .74, .34, -8, 12), (P + .19, .92, .20, -.05, .58, .72, .38, -10, 14),
        (P + .34, .92, -.14, .0, .78, .28, .52, -4, 18), (P + .5, .80, -.58, .0, .70, -.36, .55, 0, 22)]
    knees_left = [(P + .2, 0, .1, .5), (P + .4, 0, .1, .1)]
    knees_right = [(P + .3, 0, .1, -.15)]

    def root(self, t):
        a = np.clip(t - P, 0, AIR)
        return SPEED * a - GRAVITY / 2 * a * a

    def __init__(self):
        ride = self.STANCE
        near = lambda t, share, of, *row: (t, *(v + share * (a - b) for v, a, b in zip(row, getattr(ride, of), getattr(Ride, of))))
        self.leave = P + .045
        self.hips = Curve([
            (0, *ride.HIPS), near(.10, .65, "HIPS", .105, .79, -.05), (.21, .17, .60, -.045), (.244, .165, .628, -.047), (.279, .145, .714, -.052),
            (.307, .115, .826, -.062), (P, .075, .945, -.076), *self.fly_hips, (L, .05, .91, -.04), (L + .11, .15, .63, -.045),
            (L + .16, .155, .625, -.045), near(L + .36, 1, "HIPS", .095, .835, -.045), (END, *ride.HIPS)])
        self.pelvis = Curve([
            (0, *ride.PELVIS), (.21, 80, 30, 0), (P, 80, 6, 0), *self.fly_pelvis, (L, 80, 9, 0), (L + .13, 80, 32, 0),
            near(L + .36, 1, "PELVIS", 73, 17, 0), (END, *ride.PELVIS)])
        self.chest = Curve([
            (0, *ride.CHEST), near(.12, .7, "CHEST", 74, 26, 0), (.23, 80, 44, 0), (P, 74, 17, 4), *self.fly_chest, (L, 74, 20, 0),
            (L + .14, 76, 42, 0), near(L + .36, 1, "CHEST", 60, 25, 0), (END, *ride.CHEST)])
        self.head = Curve([
            (0, *ride.HEAD), (.16, 36, 30, 0), (P, 40, 34, 0), *self.fly_head, (L, 36, 34, 0), (L + .14, 26, 22, 0),
            (L + .38, 11, 9, 0), (END, *ride.HEAD)])
        self.turned = Curve([(0, 0, 0, 0), (P - .04, 0, 0, 0), (P, 34, 0, 0), *self.fly_turned, (L, 0, self.YAW, self.ROLL), (END, 0, self.YAW, self.ROLL)])
        start = self.grounded(self.leave).centre()
        self.place = Curve([
            (self.leave, *start), *((t, x, self.root(t) + y, z) for t, x, y, z in self.fly_place),
            *((t, 0, self.root(t) + .05, 0) for t in np.linspace(L - .12, L, 5)), (END, 0, .05, 0)])
        front = Curve([
            (0, *RIDE_FRONT), (.10, -.002, .165, 0, 61, 2, 0, -2), (.22, 0, .16, 0, 60, 9, 0, -9), (P - .04, 0, .162, 0, 59, 4, -8, -4),
            (P - .006, .01, .185, 0, 58, 4, -34, -4), *self.slide_front])
        back = Curve([
            (0, *RIDE_BACK), (.07, -.005, -.28, .004, 91, 6, 0, -6), (.14, -.008, -.305, 0, 89, 10, 0, -10), (.22, -.01, -.312, 0, 88, 20, 0, -20),
            (P - .04, -.01, -.312, 0, 88, 24, 0, -20), (P - .006, -.02, -.315, 0, 88, 38, -24, -24), (P + .015, -.02, -.318, 0, 88, 50, -36, -16),
            *self.slide_back])
        self.feet = {"Left": [(0, 0, "deck", front), *self.fly_front], "Right": [(0, 0, "deck", back), *self.fly_back]}
        self.knees = {"Left": Curve([(0, *STILL), (P, *STILL), *self.knees_left, (L, *STILL)]),
                      "Right": Curve([(0, *STILL), (P, *STILL), *self.knees_right, (L, 0, 0, -.1), (END, *STILL)])}
        self.arms = {
            "Left": Curve([
                (0, *ride.LEFT), (.12, .5, -.85, -.1, .35, -.85, .2, 5, 26), (.225, .5, -.85, .0, .1, -.95, .3, 0, 24),
                (.27, .56, -.8, .1, .3, -.8, .5, 0, 22), (P - .012, .72, -.55, .40, .5, .0, .8, 0, 16), *self.fly_left,
                (L - .06, .86, -.40, .22, .72, -.12, .66, 0, 20), (L + .12, .86, -.45, .2, .68, -.2, .7, -4, 16),
                near(L + .36, 1, "LEFT", .52, -.82, .15, .34, -.68, .6, 4, 25), (END, *ride.LEFT)]),
            "Right": Curve([
                (0, *ride.RIGHT), (.12, .55, -.8, -.25, .4, -.88, .1, 5, 26), (.225, .6, -.75, -.3, .3, -.9, .1, 0, 24),
                (.27, .68, -.68, -.3, .5, -.75, .1, 0, 22), (P - .012, .8, -.42, -.15, .66, -.05, .45, 0, 16), *self.fly_right,
                (L - .06, .88, -.34, .02, .76, -.04, .55, 0, 20), (L + .12, .87, -.38, -.05, .74, -.05, .6, -4, 16),
                near(L + .36, 1, "RIGHT", .52, -.84, -.04, .36, -.78, .46, 4, 25), (END, *ride.RIGHT)]),
        }

    def goal(self, side, t, run, board):
        """The space "caught" is the deck as it lies when the board has turned: both its ends are alike."""
        if run[2] == "caught":
            board = rig.Board(board.place, board.turned @ rig.rot("y", self.YAW))
            run = (*run[:2], "deck", run[3])
        return super().goal(side, t, run, board)

    def grounded(self, t):
        return rig.Board.rolling(self.tilt(t))

    def tilt(self, t):
        pitch, yaw, roll = self.turned(t)
        return rig.rot("y", -yaw) @ rig.rot("x", -pitch) @ rig.rot("z", -roll)

    def board(self, t):
        if t < self.leave:
            return self.grounded(t)
        turned = self.tilt(t)
        return rig.Board(self.place(t) - turned @ (0, rig.BOARD_CENTRE, 0), turned)


class Ollie(Trick):
    """The front shoe rolls on its side and drags up the deck to the nose, which levels the board; both knees come up and
    the board stays under the feet. A little nose down on top, flat to land."""
    name = "ollie"
    marks = {**Trick.marks, "flick": P + .11, "catch": P + .13}

    fly_hips = [
        (P + .03, .05, 1.02, -.095), (P + .1, .04, 1.195, -.09), (P + .2, .07, 1.42, -.05), (P + .3, .09, 1.50, -.045),
        (P + .37, .095, 1.515, -.04), (P + .46, .085, 1.49, -.035), (P + .55, .065, 1.405, -.035), (P + .65, .045, 1.255, -.035),
        (P + .73, .035, 1.06, -.04)]
    fly_pelvis = [(P + .15, 74, 6, 0), (P + .33, 76, 22, 0), (P + .5, 80, 18, 0)]
    fly_chest = [(P + .12, 66, 10, 6), (P + .33, 64, 36, 2), (P + .5, 70, 32, 0)]
    fly_head = [(P + .2, 34, 34, 0), (P + .5, 34, 36, 0)]
    fly_turned = [(P + .05, 48, 0, 0), (P + .09, 46, 2, 0), (P + .15, 33, 4, 0), (P + .22, 15, 4, 0), (P + .30, 0, 2, 0),
                  (P + .39, -8, 0, 0), (P + .50, -7, 0, 0), (P + .62, -2, 0, 0)]
    fly_place = [(P + .07, .0, .15, -.05), (P + .1, .0, .155, -.04), (P + .17, .0, .15, -.02), (P + .25, .0, .16, -.005), (P + .34, .0, .175, 0), (P + .44, .0, .155, 0),
                 (P + .54, .0, .10, 0), (P + .61, .0, .06, 0)]
    slide_front = [
        (P + .04, .015, .235, 0, 56, 6, -44, -4), (P + .09, .012, .285, 0, 52, 2, -40, 0), (P + .14, .005, .30, 0, 52, -2, -26, 2),
        (P + .21, 0, .295, 0, 54, -3, -12, 2), (P + .30, 0, .28, 0, 58, 2, -4, -2), (P + .45, 0, .25, 0, 61, 3, 0, -3), (L - .06, 0, .19, 0, 62, 0, 0, 0),
        *SETTLE_FRONT]
    slide_back = [
        (P + .04, -.015, -.318, .008, 88, 48, -36, -10), (P + .10, -.01, -.318, .012, 88, 42, -32, -12), (P + .18, -.005, -.312, .004, 88, 30, -20, -14),
        (P + .27, 0, -.30, 0, 89, 16, -6, -14), (P + .40, 0, -.28, 0, 90, 10, -2, -10), (P + .55, 0, -.26, 0, 90, 7, -4, -7), *SETTLE_BACK]
    fly_front, fly_back = [], []
    knees_left = [(P + .08, -.6, 0, -.5), (P + .2, -.1, .1, .1), (P + .4, 0, .1, .15)]


class Low(Ollie):
    """Only its crouch and its landing become clips: those of a rider at speed."""
    name, STANCE = "low", RideLow


class Kickflip(Trick):
    """The front shoe drags up to the nose and off over its heel edge; the ankle snaps straight and throws the board round,
    the knee lifts the foot clear. The back foot catches first."""
    name, ROLL = "kickflip", 360
    fly_turned = [
        (P + .05, 49, 0, 0), (P + .09, 50, 0, 22), (P + .15, 42, 0, 92), (P + .25, 21, 0, 182), (P + .35, 3, 0, 270),
        (P + .43, -9, 0, 335), (P + .48, -13, 0, 360), (P + .55, -8, 0, 360), (P + .64, -3, 0, 360), (L - .03, 1, 0, 360)]
    fly_place = [(P + .1, .0, .02, -.03), (P + .15, .0, .027, -.015), (P + .2, .0, .028, 0), (P + .3, .0, .02, 0), (P + .38, .0, .015, 0),
                 (P + .46, .0, .049, 0), (P + .52, 0, .05, 0), (P + .6, 0, .05, 0)]
    slide_front = [(P + .04, .035, .245, 0, 58, 6, -44, -4), (P + .075, .062, .30, .003, 58, 4, -42, -2), (P + .1, .072, .325, .035, 56, -4, -34, 4)]
    slide_back = [(P + .04, -.015, -.318, .01, 88, 48, -36, -4)]
    fly_front = [
        (P + .125, .045, "air", Curve([
            (P + .08, .285, .38, .0, 57, -6, -38, 0), (P + .09, .322, .352, .07, 57, -8, -40, 0), (P + .1, .348, .318, .17, 56, -12, -42, 4),
            (P + .11, .315, .272, .28, 54, -14, -42, 8), (P + .125, .245, .25, .41, 48, -12, -38, 10),
            (P + .15, .255, .268, .50, 36, 12, -26, -8), (P + .175, .25, .30, .565, 24, 42, -10, -24), (P + .205, .225, .34, .585, 17, 52, -2, -28),
            (P + .25, .19, .375, .53, 24, 26, 0, -8), (P + .31, .16, .38, .41, 40, 0, 0, 6), (P + .40, .13, .335, .28, 54, -5, 0, 6),
            (P + .47, .115, .28, .21, 60, 0, 0, 2), (P + .52, .10, .235, .20, 60, 4, 0, 0)])),
        (P + .525, .09, "deck", Curve([(P + .44, 0, .185, .05, 60, 6, 0, 0), (P + .525, 0, .185, 0, 62, 3, 0, 0), *SETTLE_FRONT])),
    ]
    fly_back = [
        (P + .055, .045, "air", Curve([
            (P + .01, .085, .235, -.295, 87, 50, 6, -4), (P + .05, .10, .25, -.295, 86, 48, 6, 2), (P + .1, .125, .285, -.29, 84, 36, 2, 4),
            (P + .2, .15, .34, -.275, 84, 18, 0, 6), (P + .3, .14, .355, -.25, 86, 8, 0, 6), (P + .4, .13, .35, -.25, 88, 6, 0, 2),
            (P + .47, .12, .31, -.26, 90, 8, 0, 0)])),
        (P + .465, .05, "deck", Curve([
            (P + .41, 0, -.255, .115, 90, 10, 0, 0), (P + .435, 0, -.255, .06, 90, 11, 0, -4), (P + .465, 0, -.255, 0, 90, 12, -3, -10),
            (P + .56, 0, -.255, 0, 90, 5, -5, -4), *SETTLE_BACK])),
    ]


class Heelflip(Kickflip):
    """The front shoe slides up to the nose over the toe edge; the heel pushes that edge down and kicks out to the toe side
    with the toes pulled up. He sits a little back over his heels."""
    name, ROLL = "heelflip", -360
    fly_hips = [(t, x + .03 * w, y, z) for (t, x, y, z), w in zip(Trick.fly_hips, (.2, .7, 1, 1, .9, .7, .4, .2, 0))]
    fly_turned = [
        (P + .05, 49, 0, 0), (P + .09, 50, 0, -6), (P + .12, 47, 0, -42), (P + .16, 40, 0, -104), (P + .25, 21, 0, -184), (P + .35, 3, 0, -270),
        (P + .43, -9, 0, -335), (P + .48, -13, 0, -360), (P + .55, -8, 0, -360), (P + .64, -3, 0, -360), (L - .03, 1, 0, -360)]
    fly_pelvis = [(P + .15, 68, 2, 0), (P + .35, 72, 12, 0), (P + .5, 80, 14, 0)]
    fly_chest = [(P + .12, 60, 6, 4), (P + .35, 60, 30, -2), (P + .5, 70, 31, 0)]
    slide_front = [(P + .04, -.015, .245, 0, 62, 2, -38, -2), (P + .07, -.06, .30, .0, 68, -4, -22, 4), (P + .095, -.115, .325, .008, 70, -14, -8, 8), (P + .12, -.19, .345, .03, 66, -24, 0, 12)]
    fly_front = [
        (P + .12, .03, "air", Curve([
            (P + .09, .034, .385, -.04, 82, -20, 40, 6), (P + .105, -.065, .365, -.01, 77, -22, 44, 10), (P + .12, -.17, .345, .045, 70, -28, 40, 13),
            (P + .14, -.235, .345, .14, 64, -34, 26, 16), (P + .17, -.28, .36, .235, 60, -38, 14, 18), (P + .205, -.30, .385, .325, 56, -38, 10, 18),
            (P + .25, -.275, .405, .385, 56, -28, 4, 12),
            (P + .31, -.15, .40, .35, 60, -8, 0, 6), (P + .40, .03, .345, .26, 63, -2, 0, 4), (P + .47, .10, .28, .21, 62, 1, 0, 2),
            (P + .52, .10, .235, .20, 60, 4, 0, 0)])),
        Kickflip.fly_front[1],
    ]


class Drop(Ride):
    """In the air without a pop, off a ledge: the landing's stance, arms out, waiting for the ground."""
    name, duration = "air", 1.6

    def __init__(self):
        super().__init__()
        n = self.duration
        self.hips = Curve([(0, .06, .865, -.04), (.8, .066, .85, -.036)], n)
        self.pelvis = Curve([(0, 79, 13, 0), (.8, 78, 15, 0)], n)
        self.chest = Curve([(0, 72, 24, 0), (.8, 71, 27, 0)], n)
        self.head = Curve([(0, 32, 30, 0), (.8, 33, 32, 0)], n)
        self.feet = {"Left": [(0, 0, "deck", Curve([(0, *LANDED_FRONT)]))], "Right": [(0, 0, "deck", Curve([(0, *LANDED_BACK)]))]}
        self.arms = {
            "Left": Curve([(0, .84, -.44, .22, .70, -.16, .66, 0, 20), (.7, .87, -.36, .24, .74, -.06, .64, -2, 19)], n),
            "Right": Curve([(0, .86, -.38, .02, .75, -.08, .55, 0, 20), (.9, .89, -.30, .0, .78, .02, .54, -2, 19)], n)}


TRICKS = {m.name: m for m in (Ollie, Low, Kickflip, Heelflip, Drop)}
