"""Getting on the board from the hand, and off it again. See skate_clips.py.

Each is made for a speed over the ground: the same keys, with the feet on the ground that goes by. The controller
blends between the speeds.

Usage: imported by skate_clips.py (needs numpy, skate_clips_rig.py, skate_clips_motion.py, skate_clips_moves.py).
"""
import numpy as np

import skate_clips_rig as rig
from skate_clips_motion import Curve, Move, ease
from skate_clips_moves import (
    RIDE_BACK, RIDE_CHEST, RIDE_FRONT, RIDE_HEAD, RIDE_HIPS, RIDE_LEFT, RIDE_PELVIS, RIDE_RIGHT, STILL)

SPEEDS = {"": 0., "_walk": 2.5, "_run": 8.}

# MountCarry.hang: the board in the frame of the left palm, and its middle from there.
HUNG = np.array([[0., -1, 0], [0, 0, 1], [-1, 0, 0]])
GRIP = np.array([.055, -.034, 0])
ROUND = 20


def hover(t, goal, high):
    """How high the engine has the rider: a fifth of the way to the goal with every step."""
    for i in range(int(round(t * 60))):
        high += (goal(i / 60) - high) * .2
    return rig.RIDE_HEIGHT * high


def contact(speed):
    """Half the time a foot stays down."""
    return min(.11, .3 / max(speed, .1))


class ThrowDown(Move):
    """The left hand lays the board down ahead; he hops after it, front foot first, and sinks into the ride."""
    name, duration = "throw_down", .92
    RELEASE, LAND, LEFT, FRONT, BACK = .24, .38, .12, .62, .74
    PLANT = .47
    marks = {"release": RELEASE, "land": LAND, "step_on": BACK, "ride": duration}
    # MountHandling.throwAhead
    AHEAD = .6

    def __init__(self, suffix=""):
        self.name, self.v = type(self).name + suffix, SPEEDS[suffix]
        r, l, f, b, end = self.RELEASE, self.LAND, self.FRONT, self.BACK, self.duration
        runs = self.v > 0
        deep = .04 if runs else 0.
        self.hips = Curve([
            (0, 0, .93, .0), (.10, .005, .89, -.07), (r - .05, -.03, .78 + deep, -.16), (r + .06, -.06, .70 + deep, -.19), (l + .02, -.05, .77 + deep, -.10),
            (.50, .0, .93, .09), (.57, .01, .985, .10), (f, .02, .985, .085), (b, .05, .875, .01), (.82, .06, .865, -.03), (end, *RIDE_HIPS)])
        self.pelvis = Curve([
            (0, 0, 4, 0), (.10, 4, 12, 0), (r, 14, 36, 0), (r + .06, 18, 42, 0), (l + .02, 20, 30, 0), (.50, 30, 14, 0), (f, 50, 10, 0), (b, 68, 12, 0), (end, *RIDE_PELVIS)])
        self.chest = Curve([
            (0, 0, 5, 0), (.08, -6, 12, 0), (r, 26, 47, 5), (r + .06, 32, 54, 6), (l + .01, 26, 44, 3), (.50, 26, 24, 0), (f, 42, 18, 0),
            (b, 58, 26, 0), (.82, 62, 25, 0), (end, *RIDE_CHEST)])
        self.head = Curve([(0, 0, 6, 0), (r, 8, 42, 0), (l, 4, 40, 0), (f, 8, 34, 0), (b, 14, 22, 0), (end, *RIDE_HEAD)])
        self.feet = {"Left": self.front(), "Right": self.back()}
        self.knees = {
            "Left": Curve([(0, *STILL), (r, -.15, 0, .6), (l, -.15, 0, .6), (.5, .1, 0, .5), (f, *STILL)]),
            "Right": Curve([(0, *STILL), (r, -.25, 0, .6), (.5, -.1, 0, .6), (b, *STILL)])}
        self.arms = {
            "Left": Curve([
                (0, .20, -.95, -.10, .16, -.95, .22, 0, 24), (.08, .22, -.93, -.26, .18, -.96, .10, 0, 24), (.17, .26, -.95, .16, .12, -.90, .40, 0, 24),
                (r, .30, -.80, .50, .02, -.74, .67, 0, 24), (r + .07, .22, -.66, .70, -.14, -.50, .84, 0, 20), (l + .05, .34, -.74, .56, .10, -.42, .9, 0, 20),
                (.56, .72, -.58, .36, .52, -.30, .80, 0, 20), (f + .03, .78, -.50, .30, .60, -.24, .76, 0, 20), (b + .04, .58, -.76, .24, .42, -.55, .72, 2, 24),
                (end, *RIDE_LEFT)]),
            "Right": Curve([
                (0, .24, -.95, -.05, .18, -.90, .34, 4, 24), (.12, .34, -.90, -.24, .24, -.90, .30, 4, 24), (r, .62, -.50, -.60, .52, -.66, -.30, 4, 22),
                (l, .66, -.48, -.58, .56, -.62, -.10, 4, 22), (.52, .78, -.48, -.14, .64, -.34, .58, 2, 20), (f + .03, .82, -.42, -.08, .68, -.20, .68, 0, 20),
                (b + .04, .62, -.74, -.04, .48, -.62, .62, 3, 24), (end, *RIDE_RIGHT)])}
        self.held = Curve([(0, 0, 0, 90), (.10, 0, 7, 92), (.17, 0, 2, 84), (r, 0, -12, 50), (r + .12, 0, -20, 20)])
        self.hook = Curve([(0, 1), (r - .02, 1), (r + .03, .15), (l, 0)])

    def moved(self, t):
        """How far the board has come back under him."""
        return self.AHEAD * ease(t, self.LAND, self.BACK)

    def ground(self, t):
        return self.v * t + (self.moved(t) if self.v == 0 else 0)

    def hover(self, t):
        return hover(t, lambda s: ease(s, 0, self.LAND), 0.)

    def planted(self, x, t, heading):
        """Rows of a foot on the ground with its ball there at the time t, from the heel to the toes."""
        half, z = contact(self.v), self.v * t + .06
        return [
            (t - half - .03, x, z, .015, heading, -14, 0, 4), (t - half, x, z, 0, heading, -12 if self.v else 0, 0, 4), (t - half * .4, x, z, 0, heading, 0, 0, 0),
            (t + half * .3, x, z, 0, heading, 12, 0, -10), (t + half, x, z, 0, heading, 44, 0, -30), (t + half + .04, x, z, .02, heading, 58, 0, -18)]

    def front(self):
        f, end = self.FRONT, self.duration
        on = (f, .07, "deck", Curve([(f - .09, -.005, .16, .07, 48, 2, 0, 0), (f, -.005, .17, 0, 58, 0, 0, 0), (f + .1, *RIDE_FRONT), (end, *RIDE_FRONT)]))
        if not self.v:
            stands = Curve([
                (0, .09, .09, 0, -4, 0, 0, 0), (.34, .09, .09, 0, -4, 0, 0, 0), (.39, .09, .09, 0, -4, 20, 0, -16), (.43, .09, .09, .01, -2, 40, 0, -20)])
            flies = Curve([(.38, .11, .13, -.04, -6, 18, 0, 0), (.44, .11, .26, .06, 4, 22, 0, 0), (.50, .09, .36, .24, 20, 6, 0, 4), (.56, .05, .31, .32, 38, 0, 0, 2)])
            return [(-1, 0, "ground", stands), (.43, .05, "air", flies), on]
        off = self.LEFT + contact(self.v)
        back = -self.v * contact(self.v)
        flies = Curve([
            (off, .08, .20, back - .08, 0, 56, 0, -14), (off + .07, .06, .36, back * .75 - .06, 0, 56, 0, 0), ((off + f) / 2 + .01, .07, .42, .04, 4, 22, 0, 0),
            (f - .14, .09, .38, .30, 18, 2, 0, 4), (f - .06, .05, .31, .31, 38, 0, 0, 2)])
        first, down = self.LEFT - contact(self.v), self.v * contact(self.v)
        reaches = Curve([(0, .09, .26, down + .02, 0, -4, 0, 0), (first, .09, .135, down + .03, 0, -12, 0, 4)])
        lands = [(-1, 0, "air", reaches), (max(first, .01), .03, "ground", Curve(self.planted(.08, self.LEFT, 0)))]
        return [*lands, (off + .02, .04, "air", flies), on]

    def back(self):
        b, end, p = self.BACK, self.duration, self.PLANT
        half = contact(self.v)
        on = (b, .07, "deck", Curve([(b - .09, -.005, -.24, .06, 84, 4, 0, 0), (b, -.005, -.262, 0, 90, 4, -2, -3), (b + .08, *RIDE_BACK), (end, *RIDE_BACK)]))
        off = .53 if not self.v else p + half
        gone = -self.moved(off) if not self.v else -self.v * half
        wide = -.20 if self.v else -.09
        up = Curve([
            (off, wide, .20, gone - .02, 16, 54, 0, -14), (off + .05, wide * .8, .32, gone * .8 - .06, 34, 46, 0, 0), (off + .11, .02, .36, (gone - .26) / 2 - .02, 62, 22, 0, 0),
            (b - .05, .09, .30, -.24, 82, 8, 0, 0), (b, .11, .25, -.25, 88, 5, 0, 0)])
        if not self.v:
            stands = Curve([
                (0, -.10, .08, 0, 10, 0, 0, 0), (.38, -.10, .08, 0, 12, 0, 0, 0), (.46, -.10, .08, 0, 12, 18, 0, -14), (off, -.10, .08, 0, 14, 46, 0, -30),
                (off + .04, -.10, .08, .02, 16, 58, 0, -18)])
            return [(-1, 0, "ground", stands), (off + .02, .04, "air", up), on]
        behind, down = -self.v * self.LEFT * .2 - .30, self.v * half
        swings = Curve([
            (0, -.10, .30, behind, 0, 50, 0, 0), (.10, -.12, .40, behind * .8, 0, 46, 0, 0), ((p - half) * .62, -.16, .34, .0, 4, 14, 0, 0),
            (p - half - .05, -.20, .20, down - .03, 6, -10, 0, 4), (p - half, -.20, .13, down, 8, -14, 0, 4)])
        return [(-1, 0, "air", swings), (p - half, .04, "ground", Curve(self.planted(-.20, p, 10))), (off + .02, .04, "air", up), on]

    def wear(self, shoes, deck):
        super().wear(shoes, deck)
        self.thrown = None
        return self

    def grip(self, body):
        """The board's turn and middle in the left hand, as the engine hangs it there."""
        at, palm = body.palm("Left")
        turned = palm @ HUNG
        return turned, at + turned @ GRIP

    def flight(self, skeleton, t):
        r, l = self.RELEASE, self.LAND
        if self.thrown is None:
            at = []
            for s in (r - .01, r):
                body = rig.Body(skeleton)
                self.stance(body, s, rig.Board((0, 0, 0), np.eye(3)))
                at.append(self.grip(body))
            self.thrown = at[1][0], at[1][1], (at[1][1] - at[0][1]) / .01
        turned, start, speed = self.thrown
        end = self.landed(l)
        u, h = (t - r) / (l - r), l - r
        centre = (start * (1 + 2 * u) * (1 - u) ** 2 + speed * h * u * (1 - u) ** 2 + end.centre() * u * u * (3 - 2 * u)
                  + np.array([0, -2.2, .6]) * h * u * u * (u - 1))
        # the tail goes round the left leg
        centre[0] = start[0] + (end.centre()[0] - start[0]) * u ** 2 + .04 * np.sin(np.pi * u) ** 2
        now = rig.turn(ROUND * np.sin(np.pi * u) ** 2) @ rig.between(turned, end.turned, 1 - (1 - u) ** 1.6)
        return rig.Board(centre - now @ (0, rig.BOARD_CENTRE, 0), now)

    def landed(self, t):
        return rig.Board.rolling(rig.turn(0, -11 * (1 - ease(t, self.LAND, self.LAND + .06))), z=self.AHEAD - self.moved(t))

    def stance(self, body, t, board):
        self.place = board
        Move.pose(self, body, t)
        loose, arm = body.turns["LeftHand"], body.turns["LeftForeArm"]
        frame = np.linalg.inv(loose) @ body.palm("Left")[1]
        hand = rig.between(rig.turn(*self.held(t)) @ HUNG.T @ np.linalg.inv(frame), loose, ease(t, self.RELEASE, self.RELEASE + .14))
        rolled = np.linalg.inv(arm) @ hand
        angle = np.degrees(np.arctan2(rolled[2, 1] - rolled[1, 2], rolled[1, 1] + rolled[2, 2]))
        body.turns["LeftForeArm"] = arm @ rig.rot("x", angle * .5)
        body.hand("Left", hand, self.arms["Left"](t)[7], float(self.hook(t)[0]))

    def board(self, t):
        return self.place

    def pose(self, body, t):
        if t >= self.RELEASE:
            board = self.flight(body.s, t) if t < self.LAND else self.landed(t)
            self.stance(body, t, board)
            return board
        self.stance(body, t, rig.Board((0, 0, self.AHEAD), np.eye(3)))
        turned, centre = self.grip(body)
        return rig.Board(centre - turned @ (0, rig.BOARD_CENTRE, 0), turned)


class StepOff(Move):
    """Off to the toe side, back foot first, and the chest comes round to where he goes."""
    name, duration = "step_off", .56
    BACK, FRONT = .27, .47
    # StepOff in the engine
    ASIDE, ACROSS, DOWN = .42, .40, .30
    marks = {"step_off": BACK}

    def __init__(self, suffix=""):
        self.name, self.v = type(self).name + suffix, SPEEDS[suffix]
        b, f, end = self.BACK, self.FRONT, self.duration
        self.hips = Curve([
            (0, *RIDE_HIPS), (.10, .02, .90, -.03), (b, -.02, .87, .0), (.38, .0, .90, .01), (end, .0, .92, .0)])
        self.pelvis = Curve([(0, *RIDE_PELVIS), (.12, 64, 12, 0), (b, 38, 14, 0), (f, 10, 10, 0), (end, 0, 5, 0)])
        self.chest = Curve([(0, *RIDE_CHEST), (.12, 52, 18, 0), (b, 24, 20, 0), (f, 2, 12, 0), (end, 0, 6, 0)])
        self.head = Curve([(0, *RIDE_HEAD), (.15, 20, 20, 0), (b, 10, 16, 0), (end, 0, 6, 0)])
        self.knees = {side: Curve([(0, *STILL), (b, 0, 0, .5), (end, 0, 0, .6)]) for side in rig.SIDES}
        self.arms = {
            "Left": Curve([(0, *RIDE_LEFT), (.16, .62, -.70, .20, .46, -.46, .72, 2, 24), (b, .58, -.76, .16, .42, -.60, .62, 2, 24), (end, .26, -.95, .06, .2, -.88, .36, 4, 24)]),
            "Right": Curve([(0, *RIDE_RIGHT), (.16, .64, -.70, -.16, .52, -.56, .5, 2, 24), (b, .58, -.78, -.12, .44, -.68, .5, 2, 24), (end, .26, -.95, -.04, .2, -.88, .34, 4, 24)])}
        half = contact(self.v)
        down = [self.v * h for h in (min(half, .11), min(half, .10) if self.v else 0)]
        first = self.v * (b + half)
        right = -.10 - self.ASIDE
        plants = [
            (b - .03, right, first, .015, 20, -10, 0, 4), (b, right, first, 0, 18, -8 if self.v else 0, 0, 2), (b + .05, right, first, 0, 14, 0, 0, 0)]
        plants += [(b + half * 1.3, right, first, 0, 10, 12, 0, -10), (b + half * 2, right, first, 0, 10, 46, 0, -30), (b + half * 2 + .04, right, first, .02, 10, 58, 0, -18)] \
            if self.v else [(end, right, first, 0, 10, 0, 0, 0)]
        gone = b + half * 2
        trails = [(gone + .02, .04, "air", Curve([
            (gone, -.10, .20, -down[0], 10, 56, 0, -14), (gone + .07, -.10, .36, -down[0] - .14, 4, 58, 0, 0), (gone + .16, -.10, .42, -down[0] * .5 - .1, 0, 44, 0, 0),
            (gone + .24, -.10, .38, .0, 0, 20, 0, 0)]))] if self.v else []
        self.feet = {
            "Right": [
                (-1, 0, "deck", Curve([(0, *RIDE_BACK), (.03, *RIDE_BACK), (.09, .0, -.25, .0, 84, 16, 0, -14), (.13, .0, -.24, .03, 76, 26, 0, -6)])),
                (.11, .07, "air", Curve([
                    (.04, .11, .25, -.26, 88, 12, 0, 0), (.11, .05, .31, -.22, 72, 18, 0, 0), (.17, -.06, .30, -.06 + down[0] * .4, 46, 8, 0, 0),
                    (.23, -.12, .19, .0 + down[0] * .9, 26, -6, 0, 2), (b, -.10, .13, .02 + down[0], 20, -8, 0, 2)])),
                (b, .05, "ground", Curve(plants)), *trails],
            "Left": [
                (-1, 0, "deck", Curve([(0, *RIDE_FRONT), (.20, *RIDE_FRONT), (.27, .0, .175, .0, 50, 18, 0, -16), (.31, .0, .18, .03, 42, 28, 0, -6)])),
                (.29, .07, "air", Curve([
                    (.22, .30, .25, .13, 54, 14, 0, 0), (.29, .33, .31, .14, 40, 20, 0, 0), (.36, .24, .29, .10 + down[1] * .6, 22, 8, 0, 0),
                    (.42, .13, .19, .05 + down[1], 4, -6, 0, 2), (f, .10, .13, .05 + down[1], -2, -6, 0, 2)])),
                (f, .05, "ground", Curve([
                    (f - .03, .10 - self.ASIDE, .12 + down[1] + self.v * f, .015, -4, -8, 0, 4), (f, .10 - self.ASIDE, .12 + down[1] + self.v * f, 0, -6, -6 if self.v else 0, 0, 2),
                    (f + .05, .10 - self.ASIDE, .12 + down[1] + self.v * f, 0, -6, 0, 0, 0)]))]}

    def aside(self, t):
        return self.ASIDE * ease(t, 0, self.ACROSS)

    def ground(self, t):
        return self.v * t

    def hover(self, t):
        return hover(t, lambda s: 1 - ease(s, 0, self.DOWN), 1.)

    def board(self, t):
        return rig.Board((self.aside(t), 0, 0), np.eye(3))


MOVES = {f"{m.name}{s}": lambda m=m, s=s: m(s) for m in (ThrowDown, StepOff) for s in SPEEDS}
