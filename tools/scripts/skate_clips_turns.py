"""The tricks that turn the board flat under the feet, and every trick as it is asked in the air. See
skate_clips_tricks.py.

Usage: imported by skate_clips.py (needs numpy, skate_clips_rig.py, skate_clips_motion.py, skate_clips_moves.py,
skate_clips_tricks.py).
"""
import skate_clips_rig as rig
from skate_clips_motion import Curve, Move
from skate_clips_moves import STILL
from skate_clips_tricks import LANDED_BACK, LANDED_FRONT, SETTLE_BACK, SETTLE_FRONT, L, P, Trick


class ShoveIt(Trick):
    """Backside: the back foot scoops the tail out behind him and the nose comes round over the toe side. The front
    foot goes straight up, out of its way, and is the first back on the board."""
    name, YAW = "shove_it", 180
    marks = {**Trick.marks, "flick": P + .07, "catch": P + .42}

    fly_pelvis = [(P + .15, 78, 5, 0), (P + .35, 77, 14, 0), (P + .5, 80, 15, 0)]
    fly_chest = [(P + .12, 58, 11, 4), (P + .3, 62, 30, 2), (P + .5, 72, 32, 0)]
    fly_head = [(P + .2, 42, 46, 0), (P + .5, 42, 44, 0)]
    fly_turned = [
        (P + .05, 35, 9, 0), (P + .09, 29, 32, -3), (P + .15, 17, 80, -6), (P + .22, 7, 128, -4), (P + .30, 3, 164, 0), (P + .36, 6, 178, 0),
        (P + .40, 8, 180, 0), (P + .50, 6, 180, 0), (P + .62, 2, 180, 0), (L - .03, -1, 180, 0)]
    fly_place = [(P + .1, .0, .035, -.03), (P + .15, .0, .025, -.015), (P + .2, .0, .02, 0), (P + .3, .0, .03, 0), (P + .38, .0, .05, 0),
                 (P + .46, .0, .055, 0), (P + .52, 0, .05, 0), (P + .6, 0, .05, 0)]
    slide_front = [(P + .025, .008, .20, 0, 58, 5, -30, -4), (P + .05, .006, .215, .03, 58, 2, -22, 0), (P + .09, .0, .20, .12, 58, 0, -12, 4)]
    slide_back = [(P + .03, .0, -.318, .0, 87, 46, -34, -8), (P + .06, .03, -.322, .01, 85, 44, -28, -4)]
    fly_front = [
        (P + .095, .05, "air", Curve([
            (P + .02, .10, .37, .15, 58, 0, -18, -2), (P + .065, .11, .44, .17, 58, -6, -12, 2), (P + .11, .12, .465, .185, 58, -8, -6, 4),
            (P + .17, .125, .45, .195, 58, -2, 0, 4), (P + .25, .125, .40, .20, 59, 2, 0, 2), (P + .33, .115, .33, .20, 60, 4, 0, 0),
            (P + .40, .10, .245, .20, 60, 4, 0, 0)])),
        (P + .405, .07, "caught", Curve([(P + .33, 0, .185, .045, 60, 5, 0, 0), (P + .405, 0, .185, 0, 62, 3, 0, 0), *SETTLE_FRONT])),
    ]
    fly_back = [
        (P + .065, .045, "air", Curve([
            (P + .02, .10, .225, -.295, 87, 46, 0, -4), (P + .065, .155, .245, -.30, 84, 42, -6, 4), (P + .11, .205, .295, -.295, 80, 30, -10, 8),
            (P + .17, .21, .35, -.28, 80, 18, -8, 8), (P + .25, .17, .37, -.265, 84, 10, 0, 6), (P + .33, .135, .36, -.255, 87, 8, 0, 2),
            (P + .42, .12, .328, -.26, 90, 8, 0, 0)])),
        (P + .43, .05, "caught", Curve([
            (P + .38, 0, -.255, .05, 90, 10, 0, 0), (P + .43, 0, -.255, 0, 90, 9, -3, -6), (P + .55, 0, -.255, 0, 90, 5, -5, -4), *SETTLE_BACK])),
    ]


class FrontsideShoveIt(ShoveIt):
    """The back foot scoops the tail forward, past his toes, and the nose goes round behind his heels."""
    name, YAW = "fs_shove_it", -180
    fly_pelvis = [(P + .15, 70, 4, 0), (P + .35, 74, 13, 0), (P + .5, 80, 15, 0)]
    fly_chest = [(P + .12, 74, 9, 5), (P + .3, 78, 29, 0), (P + .5, 76, 32, 0)]
    fly_turned = [(t, pitch, -yaw, -roll) for t, pitch, yaw, roll in ShoveIt.fly_turned]
    slide_back = [(P + .03, -.03, -.318, .0, 90, 44, -36, -8), (P + .06, -.05, -.322, .01, 92, 42, -30, -4)]
    fly_back = [
        (P + .065, .045, "air", Curve([
            (P + .02, .075, .225, -.295, 89, 46, 4, -4), (P + .065, .045, .245, -.295, 92, 40, 10, 4), (P + .11, .02, .295, -.285, 96, 26, 12, 8),
            (P + .17, .03, .35, -.275, 97, 14, 8, 8), (P + .25, .075, .37, -.265, 94, 8, 2, 6), (P + .33, .11, .36, -.26, 91, 8, 0, 2),
            (P + .42, .12, .328, -.26, 90, 8, 0, 0)])),
        ShoveIt.fly_back[1],
    ]


def twice(rows, catch):
    """The turns of a shove-it as those of a 360: the last half turn comes as fast as the first and ends at `catch`."""
    side = 1 if rows[-1][2] > 0 else -1
    full = [(.05, 33, 22, 0), (.09, 27, 66, -4), (.15, 15, 138, -6), (.22, 5, 216, 2), (.30, -1, 292, 4), (.38, -4, 343, 1), (.44, -7, 358, 0),
            (catch, -8, 360, 0), (.56, -5, 360, 0), (.64, -2, 360, 0)]
    return [(P + t, pitch, side * yaw, side * roll) for t, pitch, yaw, roll in full] + [(L - .03, 1, side * 360, 0)]


def later(run, by, start):
    """A run of a foot whose end, from `start` on, comes `by` seconds later."""
    at, blend, space, curve = run
    rows = [(t + (by if t >= start else 0), *v) for t, v in zip(curve.t, curve.v) if not start <= t <= L - .1 or t + by < L - .1]
    return (at + (by if at >= start else 0), blend, space, Curve(rows))


class ShoveIt360(ShoveIt):
    """A harder scoop: the board goes all the way round while the knees hold the feet up."""
    name, YAW = "shove_it_360", 360
    marks = {**ShoveIt.marks, "catch": P + .49}
    fly_turned = twice(ShoveIt.fly_turned, .48)
    fly_front = [later(r, .07, P + .25) for r in ShoveIt.fly_front]
    fly_back = [later(r, .07, P + .25) for r in ShoveIt.fly_back]


class FrontsideShoveIt360(FrontsideShoveIt):
    name, YAW = "fs_shove_it_360", -360
    marks = ShoveIt360.marks
    fly_turned = twice(FrontsideShoveIt.fly_turned, .48)
    fly_front = ShoveIt360.fly_front
    fly_back = [later(r, .07, P + .25) for r in FrontsideShoveIt.fly_back]


class Late(Trick):
    """Asked in the air: he holds the board up under his bent knees, throws it round from there and catches it before the
    ground. Times are from the moment it is asked; heights are over the board's wheels when it lands."""
    LAND = .66
    duration = LAND
    marks = {"flick": .09, "catch": .44, "land": LAND}
    CHEST, PELVIS, HEAD = (66, 30, 0), (77, 15, 0), (35, 36, 0)

    fly_place = [(0, 0, .165, 0), (.05, 0, .165, 0), (.11, 0, .115, 0), (.18, 0, .06, 0), (.28, 0, .03, 0), (.38, 0, .04, 0), (.45, 0, .055, 0)]
    off_back = (.075, .05, "air", Curve([
        (.02, .125, .35, -.30, 89, 10, -2, -6), (.075, .135, .385, -.29, 88, 12, 0, 0), (.13, .15, .405, -.28, 86, 8, 0, 4), (.24, .15, .40, -.26, 87, 6, 0, 4),
        (.34, .13, .365, -.255, 88, 7, 0, 2), (.43, .12, .328, -.26, 90, 8, 0, 0)]))
    on_front = (.475, .07, "caught", Curve([(.39, 0, .185, .05, 60, 6, 0, 0), (.475, 0, .185, 0, 62, 3, 0, 0), (LAND, *LANDED_FRONT)]))
    on_back = (.44, .05, "caught", Curve([(.39, 0, -.255, .06, 90, 10, 0, 0), (.44, 0, -.255, 0, 90, 9, -3, -6), (LAND, *LANDED_BACK)]))
    stand_front = [(0, 0, .28, 0, 58, 2, -4, -2)]
    stand_back = [(0, 0, -.295, 0, 89, 12, -4, -11), (.03, 0, -.295, .004, 89, 14, -4, -10), (.07, 0, -.295, .05, 89, 12, -2, -4)]

    def root(self, t):
        return 0.

    def __init__(self):
        n = self.LAND
        self.hips = Curve([
            (0, .09, .745, -.045), (.07, .085, .74, -.04), (.16, .07, .80, -.03), (.28, .06, .825, -.025), (.40, .05, .835, -.03),
            (.50, .045, .865, -.035), (n, .05, .91, -.04)])
        self.pelvis = Curve([(0, 76, 21, 0), (.2, *self.PELVIS), (n, 80, 9, 0)])
        self.chest = Curve([(0, 64, 35, 2), (.12, *self.CHEST), (.3, 70, 33, 0), (n, 74, 20, 0)])
        self.head = Curve([(0, 34, 35, 0), (.15, *self.HEAD), (.4, 40, 42, 0), (n, 36, 34, 0)])
        self.turned = Curve([(0, 0, 0, 0), *self.turns, (n - .03, self.END_UP, self.YAW, self.ROLL), (n, 0, self.YAW, self.ROLL)])
        self.place = Curve([*self.fly_place, (n, 0, .05, 0)])
        self.feet = {"Left": [(0, 0, "deck", Curve([*self.stand_front, *self.slide_front])), self.off_front, self.on_front],
                     "Right": [(0, 0, "deck", Curve([*self.stand_back, *self.slide_back])), self.off_back, self.on_back]}
        self.knees = {"Left": Curve([(0, 0, .1, .15), (.2, 0, .1, .1), (n, *STILL)]), "Right": Curve([(0, *STILL), (.2, 0, .1, -.15), (n, 0, 0, -.1)])}
        self.arms = {
            "Left": Curve([(0, .88, -.38, .22, .74, -.12, .62, -4, 18), (.14, .92, -.22, .30, .78, .10, .58, -6, 16), (.34, .84, -.5, .2, .7, -.28, .6, 0, 20),
                           (n, .86, -.41, .22, .71, -.13, .67, 0, 20)]),
            "Right": Curve([(0, .92, -.14, .0, .78, .28, .52, -4, 18), (.14, .92, .04, -.05, .66, .55, .42, -6, 16), (.34, .84, -.45, .0, .72, -.2, .54, 0, 20),
                            (n, .88, -.35, .01, .76, -.04, .56, 0, 20)])}

    def board(self, t):
        turned = self.tilt(t)
        return rig.Board(self.place(t) - turned @ (0, rig.BOARD_CENTRE, 0), turned)


class LateKickflip(Late):
    """The front foot slides off over the heel edge beside the nose and flicks it round."""
    name, ROLL, END_UP = "late_kickflip", 360, 1
    turns = [(.05, 4, 0, 0), (.085, 7, 0, 20), (.14, 7, 0, 92), (.23, 4, 0, 182), (.32, -2, 0, 270), (.39, -6, 0, 335), (.43, -8, 0, 360), (.52, -5, 0, 360), (.6, -1, 0, 360)]
    slide_front = [(.04, .035, .30, 0, 57, 4, -26, -2), (.07, .068, .322, .004, 56, 2, -36, 2), (.10, .08, .33, .04, 56, -4, -34, 4)]
    off_front = (.115, .04, "air", Curve([
        (.07, .28, .40, .16, 57, -6, -38, 2), (.09, .32, .37, .22, 56, -10, -40, 4), (.115, .27, .335, .34, 52, -12, -40, 8), (.14, .25, .33, .45, 42, 2, -32, 0),
        (.17, .245, .345, .53, 28, 34, -12, -20), (.20, .225, .37, .56, 18, 50, -2, -28), (.25, .19, .395, .51, 25, 24, 0, -8), (.31, .16, .385, .39, 42, 0, 0, 6),
        (.38, .13, .345, .28, 54, -4, 0, 6), (.44, .115, .30, .21, 59, 1, 0, 2), (.475, .10, .25, .20, 60, 4, 0, 0)]))
    slide_back = []


class LateHeelflip(Late):
    """The heel pushes off over the toe edge and kicks out to that side."""
    name, ROLL, END_UP = "late_heelflip", -360, 1
    CHEST, PELVIS = (60, 28, -2), (73, 14, 0)
    turns = [(.05, 3, 0, 0), (.09, 7, 0, -10), (.15, 8, 0, -92), (.24, 4, 0, -184), (.32, -2, 0, -270), (.39, -6, 0, -335), (.43, -8, 0, -360), (.52, -5, 0, -360), (.6, -1, 0, -360)]
    slide_front = [(.04, -.05, .30, 0, 65, -2, -12, 2), (.07, -.115, .315, .008, 69, -12, -4, 8), (.10, -.19, .33, .03, 66, -22, 0, 12)]
    off_front = (.10, .03, "air", Curve([
        (.07, .03, .39, .13, 77, -18, 24, 8), (.085, -.07, .375, .155, 74, -22, 28, 10), (.10, -.16, .36, .18, 69, -28, 28, 13), (.125, -.23, .36, .24, 63, -34, 20, 16),
        (.155, -.27, .375, .30, 59, -38, 12, 18), (.19, -.285, .395, .35, 56, -36, 8, 18), (.24, -.25, .41, .38, 56, -26, 4, 12), (.30, -.13, .40, .34, 60, -8, 0, 6),
        (.37, .03, .36, .26, 63, -2, 0, 4), (.44, .10, .30, .21, 62, 1, 0, 2), (.475, .10, .25, .20, 60, 4, 0, 0)]))
    slide_back = []


class LateShoveIt(Late):
    """The back foot sweeps the tail out behind him, the front foot only makes room."""
    name, YAW, END_UP = "late_shove_it", 180, -1
    HEAD = (42, 44, 0)
    turns = [(.04, 2, 3, 0), (.08, 4, 22, -3), (.14, 5, 70, -6), (.21, 3, 122, -3), (.29, 4, 164, 0), (.36, 7, 179, 0), (.40, 8, 180, 0), (.5, 5, 180, 0), (.6, 1, 180, 0)]
    slide_front = [(.04, 0, .27, .01, 58, 1, -4, 0), (.09, 0, .25, .10, 58, 0, -2, 2)]
    off_front = (.09, .05, "air", Curve([
        (.03, .11, .38, .22, 58, 0, -2, 0), (.09, .12, .43, .205, 58, -3, 0, 3), (.16, .125, .435, .20, 58, 0, 0, 4), (.26, .125, .40, .20, 59, 2, 0, 2),
        (.36, .115, .33, .20, 60, 4, 0, 0), (.44, .10, .27, .20, 60, 4, 0, 0)]))
    stand_back = [(0, 0, -.295, 0, 89, 12, -4, -11)]
    slide_back = [(.04, .008, -.305, 0, 88, 20, -16, -12), (.08, .035, -.305, .01, 86, 24, -16, -6)]
    off_back = (.095, .05, "air", Curve([
        (.04, .14, .36, -.30, 87, 20, -10, -6), (.095, .18, .375, -.30, 83, 22, -10, 4), (.15, .205, .40, -.285, 81, 16, -8, 8), (.24, .17, .40, -.265, 84, 8, 0, 6),
        (.34, .135, .365, -.255, 87, 7, 0, 2), (.43, .12, .328, -.26, 90, 8, 0, 0)]))


class LateFrontsideShoveIt(LateShoveIt):
    """The back foot sweeps the tail forward."""
    name, YAW = "late_fs_shove_it", -180
    CHEST, PELVIS = (74, 30, 0), (74, 14, 0)
    turns = [(t, pitch, -yaw, -roll) for t, pitch, yaw, roll in LateShoveIt.turns]
    slide_back = [(.04, -.01, -.305, 0, 90, 20, -18, -12), (.08, -.035, -.305, .01, 92, 24, -18, -6)]
    off_back = (.095, .05, "air", Curve([
        (.04, .11, .385, -.30, 90, 18, -6, -6), (.095, .07, .395, -.30, 93, 16, 4, 4), (.15, .045, .40, -.285, 96, 14, 8, 8), (.24, .08, .40, -.265, 94, 7, 2, 6),
        (.34, .115, .365, -.255, 91, 7, 0, 2), (.43, .12, .328, -.26, 90, 8, 0, 0)]))


class LateShoveIt360(LateShoveIt):
    name, YAW, END_UP = "late_shove_it_360", 360, 1
    turns = [(.04, 2, 6, 0), (.08, 4, 44, -4), (.14, 5, 120, -6), (.21, 2, 206, 2), (.28, -1, 284, 4), (.35, -4, 340, 1), (.41, -7, 358, 0), (.44, -8, 360, 0),
             (.52, -5, 360, 0), (.6, -1, 360, 0)]


class LateFrontsideShoveIt360(LateFrontsideShoveIt):
    name, YAW, END_UP = "late_fs_shove_it_360", -360, 1
    turns = [(t, pitch, -yaw, -roll) for t, pitch, yaw, roll in LateShoveIt360.turns]


TURNS = {m.name: m for m in (
    ShoveIt, FrontsideShoveIt, ShoveIt360, FrontsideShoveIt360, LateKickflip, LateHeelflip, LateShoveIt, LateFrontsideShoveIt, LateShoveIt360,
    LateFrontsideShoveIt360)}
