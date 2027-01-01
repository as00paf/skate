"""The moves, key by key. Seconds; places in metres; turns are heading (0 the nose, 90 the toe side), pitch (front
down), roll (left side up). See skate_clips.py.

Usage: imported by skate_clips.py (needs numpy, skate_clips_rig.py, skate_clips_motion.py).
"""
import numpy as np

import skate_clips_rig as rig
from skate_clips_motion import Curve, Move

RIDE_HIPS = (.055, .935, -.045)
RIDE_PELVIS, RIDE_CHEST, RIDE_HEAD = (76, 8, 0), (66, 14, 0), (18, 4, 0)
RIDE_FRONT = (-.005, .17, 0, 62, 0, 0, 0)
RIDE_BACK = (-.005, -.265, 0, 92, 0, -5, 0)
RIDE_LEFT = (.42, -.88, .10, .30, -.75, .50, 6, 26)
RIDE_RIGHT = (.45, -.88, .02, .36, -.80, .42, 6, 26)
STILL = (0, 0, 0)


class Ride(Move):
    """Side-on over the bolts, breathing, with a slow shift of weight between the feet."""
    name, duration, loop = "ride", 3.2, True

    def __init__(self):
        n = self.duration
        x, y, z = RIDE_HIPS
        self.hips = Curve([(0, x, y, z), (.8, x + .006, y - .012, z + .006), (1.6, x + .002, y - .004, z + .014),
                           (2.4, x + .008, y - .016, z + .004)], n)
        self.pelvis = Curve([(0, *RIDE_PELVIS), (1.6, 75, 9, 0)], n)
        self.chest = Curve([(0, *RIDE_CHEST), (.9, 65, 16, .6), (1.8, 67, 14.5, 0), (2.5, 66, 16.5, -.4)], n)
        self.head = Curve([(0, *RIDE_HEAD), (1.7, 21, 5, 0)], n)
        self.feet = {"Left": [(0, 0, "deck", Curve([(0, *RIDE_FRONT)]))], "Right": [(0, 0, "deck", Curve([(0, *RIDE_BACK)]))]}
        self.knees = {side: Curve([(0, *STILL)]) for side in rig.SIDES}
        self.arms = {"Left": Curve([(0, *RIDE_LEFT), (1.7, .46, -.86, .12, .33, -.74, .52, 5, 28)], n),
                     "Right": Curve([(0, *RIDE_RIGHT), (1.5, .49, -.86, .0, .40, -.78, .42, 5, 28)], n)}


class Push(Move):
    """The back foot pushes: the front foot turns to the nose, one long stroke, and back over the tail."""
    name, duration, loop = "push", 1.6, True
    SPEED = 3.75
    PLANT, OFF = .50, .70
    marks = {"step_off": .18, "plant": PLANT, "toe_off": OFF, "step_on": 1.36}

    def ground(self, t):
        return self.SPEED * (t - self.PLANT)

    def __init__(self):
        n, a, b = self.duration, self.PLANT, self.OFF
        looped = lambda *rows: Curve(rows, n)
        self.hips = looped(
            (0, *RIDE_HIPS), (.14, .035, .93, .03), (.27, .0, .955, .10), (.40, -.02, .955, .135), (a, -.03, .915, .15),
            (a + .1, -.03, .84, .14), (b, -.02, .805, .13), (.80, -.015, .815, .125), (.90, -.01, .85, .12), (1.02, .0, .915, .11), (1.14, .015, .965, .09),
            (1.27, .035, .955, .02), (1.40, .05, .915, -.04), (1.5, .055, .925, -.047))
        self.pelvis = looped(
            (0, *RIDE_PELVIS), (.14, 58, 10, 0), (.27, 30, 10, 0), (.40, 14, 10, 0), (a, 8, 16, 0), (a + .12, 14, 26, 0),
            (b, 24, 34, 0), (.84, 32, 33, 0), (1.0, 40, 21, 0), (1.14, 54, 12, 0), (1.27, 68, 9, 0), (1.42, 76, 11, 0))
        self.chest = looped(
            (0, *RIDE_CHEST), (.14, 54, 14, 0), (.27, 38, 12, 0), (.40, 30, 14, 0), (a, 22, 24, 0), (a + .12, 4, 38, 0),
            (b, -8, 47, 0), (.84, -6, 45, 0), (1.0, 12, 28, 0), (1.14, 36, 17, 0), (1.27, 54, 14, 0), (1.42, 65, 18, 0))
        self.head = looped(
            (0, *RIDE_HEAD), (.27, 14, 8, 0), (a, 6, 14, 0), (b, 2, 16, 0), (1.0, 6, 10, 0), (1.3, 14, 5, 0))
        front = looped(
            (0, *RIDE_FRONT), (.10, -.005, .172, .004, 54, -5, 0, 0), (.24, -.005, .19, .004, 20, -5, 0, 0), (.33, -.005, .195, 0, 12, 0, 0, 0),
            (1.12, -.005, .195, 0, 12, 0, 0, 0), (1.22, -.005, .19, .004, 22, -5, 0, 0), (1.38, -.005, .172, .004, 56, -5, 0, 0),
            (1.46, *RIDE_FRONT))
        self.feet = {
            "Left": [(-1, 0, "deck", front)],
            "Right": [
                (-1, 0, "deck", Curve([(0, *RIDE_BACK), (.12, *RIDE_BACK), (.19, -.01, -.255, .0, 80, 18, 0, -16), (.25, -.04, -.23, .05, 66, 30, 0, -8)])),
                (.26, .08, "air", Curve([
                    (.18, .10, .26, -.27, 80, 16, 0, 0), (.27, -.05, .285, -.18, 52, 26, 0, 0), (.36, -.165, .225, .02, 24, 8, 0, 0),
                    (.44, -.195, .165, .20, 10, -12, 0, 6), (.51, -.195, .125, .285, 6, -14, 0, 8)])),
                (a + .02, .05, "ground", Curve([
                    (a - .05, -.20, .50, .0, 6, -14, 0, 6), (a, -.20, .50, 0, 6, -9, 0, 4), (a + .035, -.20, .50, 0, 6, 0, 0, 0),
                    (a + .09, -.20, .50, 0, 7, 3, 0, -3), (a + .145, -.20, .50, 0, 8, 22, 0, -20), (b, -.20, .50, 0, 9, 46, 0, -32),
                    (b + .05, -.20, .50, .02, 9, 60, 0, -20)])),
                (b + .035, .05, "air", Curve([
                    (b - .02, -.185, .20, -.34, 9, 42, 0, -22), (b + .04, -.18, .275, -.46, 12, 62, 0, -4), (b + .11, -.17, .35, -.515, 18, 70, 0, 6),
                    (b + .19, -.15, .385, -.505, 26, 64, 0, 6), (1.0, -.10, .375, -.44, 40, 46, 0, 4), (1.10, -.03, .35, -.36, 58, 30, 0, 2),
                    (1.20, .06, .325, -.29, 78, 16, 0, 0), (1.30, .115, .27, -.262, 90, 8, 0, 0), (1.36, .12, .235, -.262, 92, 6, 0, 0)])),
                (1.345, .10, "deck", Curve([
                    (1.24, -.005, -.262, .06, 90, 10, 0, 0), (1.345, -.005, -.265, 0, 92, 7, 0, -6), (1.42, *RIDE_BACK), (n, *RIDE_BACK)])),
            ],
        }
        self.knees = {"Left": looped((0, *STILL)), "Right": looped((0, *STILL), (.4, 0, 0, .3), (.75, 0, -.2, .3), (1.0, 0, -.2, .3), (1.3, *STILL))}
        self.arms = {
            "Left": looped(
                (0, *RIDE_LEFT), (.27, .40, -.84, .32, .22, -.45, .85, 0, 26), (.42, .36, -.82, .42, .15, -.3, .9, 0, 24),
                (a + .06, .38, -.9, .05, .25, -.8, .5, 4, 24), (b, .46, -.55, -.70, .30, -.88, .10, 6, 22), (.84, .46, -.48, -.74, .30, -.86, .05, 6, 22),
                (1.02, .44, -.85, -.22, .3, -.92, .15, 6, 24), (1.2, .46, -.87, .0, .34, -.82, .4, 6, 25), (1.4, .45, -.87, .1, .32, -.74, .52, 6, 26)),
            "Right": looped(
                (0, *RIDE_RIGHT), (.27, .46, -.76, -.42, .38, -.85, -.12, 6, 24), (.42, .48, -.68, -.55, .4, -.86, -.2, 6, 22),
                (a + .06, .42, -.88, -.1, .28, -.7, .55, 4, 22), (b, .30, -.50, .80, .02, .10, .98, 0, 22), (.84, .30, -.46, .82, .02, .14, .98, 0, 22),
                (1.02, .40, -.82, .3, .2, -.55, .75, 4, 24), (1.2, .46, -.86, .05, .34, -.76, .5, 6, 25), (1.4, .47, -.87, .02, .36, -.78, .45, 6, 26)),
        }


class Carve(Ride):
    """Ride, leaned into a turn from the ankles: the board rolls a little, the hips go inside, the head stays level."""
    LEAN, ROLL = 0, 0

    def lean(self, t):
        return self.LEAN

    def board(self, t):
        return rig.Board.rolling(rig.rot("z", self.ROLL))


class CarveToe(Carve):
    """Knees pressed over the toes, chest open to the turn."""
    name, LEAN, ROLL = "carve_toe", 13, 3

    def __init__(self):
        super().__init__()
        n, x, y, z = self.duration, .075, .875, -.03
        self.hips = Curve([(0, x, y, z), (.8, x + .006, y - .012, z + .006), (1.6, x + .002, y - .004, z + .012),
                           (2.4, x + .008, y - .014, z + .004)], n)
        self.pelvis = Curve([(0, 70, 15, 0), (1.6, 69, 16, 0)], n)
        self.chest = Curve([(0, 56, 22, 0), (1.6, 57, 24, 0)], n)
        self.head = Curve([(0, 14, 8, 0), (1.7, 17, 9, 0)], n)
        self.arms = {
            "Left": Curve([(0, .66, -.72, .16, .52, -.5, .62, 2, 24), (1.7, .68, -.7, .18, .54, -.48, .62, 2, 25)], n),
            "Right": Curve([(0, .68, -.70, -.12, .58, -.62, .34, 4, 24), (1.5, .70, -.68, -.12, .6, -.6, .34, 4, 25)], n)}


class CarveHeel(Carve):
    """Sitting back over the heels, chest and arms forward to balance."""
    name, LEAN, ROLL = "carve_heel", -11, -3

    def __init__(self):
        super().__init__()
        n, x, y, z = self.duration, .085, .845, -.045
        self.hips = Curve([(0, x, y, z), (.8, x + .006, y - .012, z + .006), (1.6, x + .002, y - .004, z + .012),
                           (2.4, x + .008, y - .014, z + .004)], n)
        self.pelvis = Curve([(0, 78, 17, 0), (1.6, 77, 18, 0)], n)
        self.chest = Curve([(0, 66, 32, 0), (1.6, 65, 34, 0)], n)
        self.head = Curve([(0, 12, 10, 0), (1.7, 15, 11, 0)], n)
        self.arms = {
            "Left": Curve([(0, .58, -.62, .46, .36, -.34, .86, 0, 24), (1.7, .6, -.6, .48, .38, -.32, .86, 0, 25)], n),
            "Right": Curve([(0, .62, -.66, .34, .44, -.44, .78, 2, 24), (1.5, .64, -.64, .36, .46, -.42, .78, 2, 25)], n)}


class Mongo(Push):
    """The front foot pushes: the back foot turns to the nose and carries him, the front foot strokes on the heel side
    and comes back over the front bolts."""
    name = "push_mongo"
    marks = {**Push.marks, "step_on": 1.38}

    def __init__(self):
        n, a, b = self.duration, self.PLANT, self.OFF
        looped = lambda *rows: Curve(rows, n)
        self.hips = looped(
            (0, *RIDE_HIPS), (.14, .04, .925, -.12), (.27, .025, .945, -.17), (.40, .025, .945, -.175), (a, .03, .905, -.165),
            (a + .1, .03, .835, -.175), (b, .02, .80, -.185), (.80, .015, .81, -.19), (.90, .015, .845, -.195),
            (1.02, .015, .91, -.20), (1.14, .025, .955, -.19), (1.27, .04, .95, -.14), (1.40, .05, .92, -.075), (1.5, .055, .928, -.05))
        self.pelvis = looped(
            (0, *RIDE_PELVIS), (.14, 58, 10, 0), (.27, 34, 10, 0), (.40, 17, 10, 0), (a, 10, 16, 0), (a + .12, 3, 26, 0),
            (b, -6, 34, 0), (.84, -9, 33, 0), (1.0, 2, 21, 0), (1.14, 24, 12, 0), (1.27, 50, 9, 0), (1.42, 72, 9, 0))
        self.chest = looped(
            (0, *RIDE_CHEST), (.14, 52, 14, 0), (.27, 32, 12, 0), (.40, 16, 14, 0), (a, 4, 24, 0), (a + .12, 14, 38, 0),
            (b, 24, 46, 0), (.84, 24, 44, 0), (1.0, 14, 28, 0), (1.14, 24, 17, 0), (1.27, 44, 14, 0), (1.42, 62, 15, 0))
        self.head = looped(
            (0, *RIDE_HEAD), (.27, 12, 8, 0), (a, 2, 14, 0), (b, 2, 16, 0), (1.0, 4, 10, 0), (1.3, 14, 5, 0))
        back = looped(
            (0, *RIDE_BACK), (.09, -.005, -.24, .006, 80, -5, 0, 0), (.21, .0, -.165, .006, 30, -5, 0, 0), (.30, .0, -.15, 0, 12, 0, 0, 0),
            (1.12, .0, -.15, 0, 12, 0, 0, 0), (1.22, .0, -.165, .006, 28, -5, 0, 0), (1.38, -.005, -.24, .006, 80, -5, 0, 0),
            (1.48, *RIDE_BACK))
        self.feet = {
            "Right": [(-1, 0, "deck", back)],
            "Left": [
                (-1, 0, "deck", Curve([(0, *RIDE_FRONT), (.12, *RIDE_FRONT), (.20, .0, .17, .02, 50, 12, 0, -10), (.25, .02, .17, .06, 40, 18, 0, -6)])),
                (.27, .08, "air", Curve([
                    (.18, .06, .27, .12, 48, 12, 0, 0), (.27, .15, .285, .09, 28, 8, 0, 0), (.36, .205, .225, .06, 10, 0, 0, 0),
                    (.44, .205, .165, .0, -2, -12, 0, 6), (.51, .20, .125, -.05, -6, -14, 0, 8)])),
                (a + .02, .05, "ground", Curve([
                    (a - .05, .20, .165, .0, -6, -14, 0, 6), (a, .20, .165, 0, -6, -9, 0, 4), (a + .035, .20, .165, 0, -6, 0, 0, 0),
                    (a + .09, .20, .165, 0, -7, 3, 0, -3), (a + .145, .20, .165, 0, -8, 22, 0, -20), (b, .20, .165, 0, -9, 46, 0, -32),
                    (b + .05, .20, .165, .02, -9, 60, 0, -20)])),
                (b + .035, .05, "air", Curve([
                    (b - .02, .185, .20, -.675, -9, 42, 0, -22), (b + .04, .18, .275, -.795, -10, 62, 0, -4), (b + .11, .175, .35, -.84, -8, 68, 0, 6),
                    (b + .19, .17, .37, -.78, -4, 58, 0, 6), (1.0, .17, .345, -.56, 4, 34, 0, 4), (1.10, .175, .315, -.27, 14, 14, 0, 2),
                    (1.20, .165, .30, .01, 30, 2, 0, 0), (1.29, .12, .275, .13, 50, 2, 0, 0), (1.38, .09, .235, .155, 60, 4, 0, 0)])),
                (1.375, .10, "deck", Curve([
                    (1.27, -.005, .17, .06, 56, 6, 0, 0), (1.375, -.005, .17, 0, 62, 4, 0, -4), (1.45, *RIDE_FRONT), (n, *RIDE_FRONT)])),
            ],
        }
        self.knees = {"Right": looped((0, *STILL)), "Left": looped((0, *STILL), (.4, 0, 0, .3), (.75, 0, -.2, .3), (1.0, 0, -.2, .3), (1.3, *STILL))}
        self.arms = {
            "Right": looped(
                (0, *RIDE_RIGHT), (.27, .42, -.84, .28, .24, -.5, .82, 2, 26), (.42, .38, -.82, .42, .15, -.3, .9, 0, 24),
                (a + .06, .38, -.9, .05, .25, -.8, .5, 4, 24), (b, .46, -.55, -.70, .30, -.88, .10, 6, 22), (.84, .46, -.48, -.74, .30, -.86, .05, 6, 22),
                (1.02, .44, -.85, -.22, .3, -.92, .15, 6, 24), (1.2, .46, -.87, .0, .34, -.82, .4, 6, 25), (1.4, .45, -.87, .02, .35, -.8, .43, 6, 26)),
            "Left": looped(
                (0, *RIDE_LEFT), (.27, .46, -.78, -.36, .38, -.85, -.05, 6, 24), (.42, .48, -.68, -.55, .4, -.86, -.2, 6, 22),
                (a + .06, .42, -.88, -.1, .28, -.7, .55, 4, 22), (b, .30, -.50, .80, .02, .10, .98, 0, 22), (.84, .30, -.46, .82, .02, .14, .98, 0, 22),
                (1.02, .40, -.82, .3, .2, -.55, .75, 4, 24), (1.2, .44, -.86, .12, .3, -.74, .54, 6, 25), (1.4, .42, -.88, .1, .3, -.75, .51, 6, 26)),
        }


class FromStanding:
    """The first push of `of`: the foot is down sooner and the stroke lasts longer, as the board is still slow."""
    loop = False

    def __init__(self, of):
        self.of, a, b = of, of.PLANT, of.OFF
        self.name, plant, off = of.name + "_start", .43, .79
        self.duration = off + of.duration - b
        self.clock = Curve([(0, 0), (plant * .5, a * .52), (plant, a), (plant + (off - plant) * .5, a + (b - a) * .46), (off, b), (off + .1, b + .1),
                            (off + .2, b + .2), (self.duration, of.duration)])
        back = lambda t: float(np.interp(t, *(lambda s: ([float(self.clock(x)[0]) for x in s], s))(np.linspace(0, self.duration, 600))))
        self.marks = {name: back(t) for name, t in of.marks.items()}

    def wear(self, shoes, deck):
        self.of.wear(shoes, deck)
        return self

    def root(self, t):
        return 0.

    def ground(self, t):
        return self.of.ground(float(self.clock(t)[0]))

    def pose(self, body, t):
        return self.of.pose(body, float(self.clock(t)[0]))


class Brake(Move):
    """The back foot goes down beside the board and its sole drags; the weight stays on the front foot. The drag repeats
    between `drag` and `lift`."""
    name, duration = "brake", 2.0
    DRAG, LIFT = .45, 1.45
    marks = {"drag": DRAG}

    def __init__(self):
        a, b, end = self.DRAG, self.LIFT, self.duration
        still = lambda row, *more: [(a, *row), *((t, *(p + q for p, q in zip(row, d))) for t, d in more), (b, *row)]
        self.hips = Curve([
            (0, *RIDE_HIPS), (.13, .035, .92, .035), (.25, .0, .93, .10), (.36, -.02, .90, .115),
            *still((-.035, .845, .10), (a + .3, (.0, -.010, .006)), (a + .62, (.002, .004, -.004))),
            (b + .12, -.02, .90, .11), (b + .24, .005, .945, .08), (b + .37, .035, .945, .02), (b + .47, .05, .93, -.03), (end, *RIDE_HIPS)])
        self.pelvis = Curve([
            (0, *RIDE_PELVIS), (.13, 58, 10, 0), (.25, 36, 9, 0), (.36, 26, 10, 0), *still((24, 12, 0), (a + .4, (1, 1, 0))),
            (b + .14, 32, 10, 0), (b + .28, 54, 9, 0), (b + .42, 70, 9, 0), (end, *RIDE_PELVIS)])
        self.chest = Curve([
            (0, *RIDE_CHEST), (.13, 56, 13, 0), (.25, 42, 10, 0), (.36, 36, 12, 0), *still((34, 15, -3), (a + .35, (1, 2, 1)), (a + .7, (-1, .5, -.5))),
            (b + .14, 38, 12, 0), (b + .28, 52, 12, 0), (b + .42, 62, 14, 0), (end, *RIDE_CHEST)])
        self.head = Curve([(0, *RIDE_HEAD), (.3, 10, 8, 0), *still((6, 12, 0), (a + .5, (2, 1, 0))), (b + .3, 13, 6, 0), (end, *RIDE_HEAD)])
        turned = (-.005, .19, 0, 22, 0, 0, 0)
        self.feet = {
            "Left": [(-1, 0, "deck", Curve([
                (0, *RIDE_FRONT), (.10, -.005, .172, .004, 54, -5, 0, 0), (.24, -.005, .187, .004, 28, -5, 0, 0), (.33, *turned),
                (b + .15, *turned), (b + .25, -.005, .187, .004, 30, -5, 0, 0), (b + .40, -.005, .172, .004, 56, -5, 0, 0),
                (b + .47, *RIDE_FRONT)]))],
            "Right": [
                (-1, 0, "deck", Curve([(0, *RIDE_BACK), (.09, *RIDE_BACK), (.16, -.01, -.255, .0, 80, 18, 0, -16), (.22, -.04, -.23, .05, 66, 30, 0, -8)])),
                (.23, .08, "air", Curve([
                    (.15, .10, .26, -.27, 80, 16, 0, 0), (.24, -.05, .285, -.18, 56, 22, 0, 0), (.32, -.165, .225, -.06, 34, 6, 0, 0),
                    (.39, -.20, .17, .02, 24, -6, 0, 2), (.46, -.205, .135, .035, 20, -8, 0, 4)])),
                (a, .05, "ground", Curve([
                    (a - .06, -.21, .185, .0, 20, -9, 0, 5), (a, -.21, .185, 0, 20, -4, 0, 2), (a + .25, -.21, .175, 0, 20, -3, 0, 2),
                    (a + .5, -.21, .19, 0, 21, -5, 0, 3), (a + .75, -.21, .18, 0, 20, -3, 0, 2), (b, -.21, .185, 0, 20, -4, 0, 2),
                    (b + .05, -.21, .17, .01, 20, 6, 0, -4)])),
                (b + .05, .05, "air", Curve([
                    (b, -.205, .14, .03, 20, 2, 0, 0), (b + .06, -.20, .175, -.02, 24, 16, 0, -4), (b + .14, -.17, .26, -.14, 38, 26, 0, 0),
                    (b + .23, -.07, .315, -.24, 60, 20, 0, 0), (b + .32, .06, .305, -.275, 82, 14, 0, 0), (b + .40, .115, .255, -.265, 90, 8, 0, 0),
                    (b + .45, .12, .235, -.262, 92, 6, 0, 0)])),
                (b + .43, .09, "deck", Curve([
                    (b + .33, -.005, -.262, .06, 90, 10, 0, 0), (b + .43, -.005, -.265, 0, 92, 7, 0, -6), (b + .5, *RIDE_BACK), (end, *RIDE_BACK)])),
            ],
        }
        self.knees = {"Left": Curve([(0, *STILL)]), "Right": Curve([(0, *STILL), (.4, 0, 0, .3), (b, 0, 0, .3), (b + .4, *STILL)])}
        self.arms = {
            "Left": Curve([
                (0, *RIDE_LEFT), (.25, .60, -.72, .28, .44, -.44, .78, 2, 25),
                *still((.72, -.60, .30, .58, -.26, .76, 0, 22), (a + .4, (.02, .03, 0, .01, .04, 0, 0, 1))),
                (b + .25, .56, -.78, .18, .4, -.6, .66, 4, 25), (end, *RIDE_LEFT)]),
            "Right": Curve([
                (0, *RIDE_RIGHT), (.25, .62, -.74, -.18, .52, -.7, .2, 4, 24),
                *still((.76, -.60, -.22, .68, -.46, .36, 2, 22), (a + .45, (.02, .03, 0, .01, .04, 0, 0, 1))),
                (b + .25, .6, -.78, -.06, .46, -.72, .4, 5, 25), (end, *RIDE_RIGHT)]),
        }


MOVES = {m.name: m for m in (Ride, CarveToe, CarveHeel, Push, Mongo, Brake)}
MOVES |= {f"{m.name}_start": lambda m=m: FromStanding(m()) for m in (Push, Mongo)}
