"""The other landings, and what follows when it goes wrong: running it out, the pose of a fall and getting up again.
The units are those of skate_clips_moves.py.

Usage: imported by skate_clips.py (needs numpy, skate_clips_rig.py, skate_clips_motion.py, skate_clips_moves.py,
skate_clips_feet.py, skate_clips_tricks.py).
"""
import numpy as np

import skate_clips_rig as rig
from skate_clips_feet import contact, hover
from skate_clips_motion import Curve, Move, ease
from skate_clips_moves import STILL
from skate_clips_tricks import LANDED_BACK, LANDED_FRONT, RIDE_BACK, RIDE_FRONT, L, Low, Ollie


class Landing(Move):
    """Goes on from the end of a trick, at its speed, to the pose of its stance."""
    GIVE = []

    def __init__(self, trick):
        self.trick, self.name = trick, type(self).name + ("" if trick is Ollie else "_low")
        before, ride, end = trick(), trick.STANCE, self.duration
        row = lambda of: [(t, *of(L + t)) for t in (-.06, 0)]
        self.hips = Curve([*row(before.hips), *self.HIPS, (end, *ride.HIPS)])
        self.pelvis = Curve([*row(before.pelvis), *self.PELVIS, (end, *ride.PELVIS)])
        self.chest = Curve([*row(before.chest), *self.CHEST, (end, *ride.CHEST)])
        self.head = Curve([*row(before.head), *self.HEAD, (end, *ride.HEAD)])
        self.feet = {
            "Left": [(0, 0, "deck", Curve([(0, *LANDED_FRONT), (end - .15, *LANDED_FRONT), (end, *RIDE_FRONT)]))],
            "Right": [(0, 0, "deck", Curve([(0, 0, -.255, 0, 90, 1, -5, 0), (.03, *LANDED_BACK), (end, *RIDE_BACK)]))]}
        self.knees = {side: Curve([(0, *STILL)]) for side in rig.SIDES}
        self.arms = {"Left": Curve([*row(before.arms["Left"]), *self.LEFT, (end, *ride.LEFT)]),
                     "Right": Curve([*row(before.arms["Right"]), *self.RIGHT, (end, *ride.RIGHT)])}
        self.give = Curve([(0, 0, 0), *self.GIVE, (end, 0, 0)])

    def board(self, t):
        yaw, roll = self.give(t)
        return rig.Board.rolling(rig.turn(yaw) @ rig.rot("z", roll))


class Soft(Landing):
    """From a small drop: the knees take it, the arms stay low."""
    name, duration = "land_soft", .42
    HIPS = [(.09, .105, .775, -.045), (.15, .11, .77, -.045), (.30, .092, .85, -.042)]
    PELVIS = [(.10, 77, 18, 0), (.30, 72, 14, 0)]
    CHEST = [(.11, 68, 28, 0), (.30, 56, 22, 0)]
    HEAD = [(.12, 22, 18, 0), (.30, 9, 8, 0)]
    LEFT = [(.10, .72, -.62, .2, .56, -.38, .7, 0, 20), (.28, .42, -.86, .16, .24, -.74, .62, 4, 26)]
    RIGHT = [(.10, .74, -.6, .0, .6, -.36, .56, 0, 20), (.28, .44, -.88, -.05, .28, -.82, .44, 4, 26)]


class Hard(Landing):
    """From high up: all the way down with the chest on the knees and a hand toward the ground, and slowly up again."""
    name, duration = "land_hard", 1.0
    HIPS = [(.10, .19, .56, -.05), (.15, .225, .475, -.05), (.24, .23, .465, -.05), (.42, .195, .56, -.05), (.70, .12, .80, -.045)]
    PELVIS = [(.13, 80, 46, 0), (.24, 80, 50, 0), (.45, 78, 40, 0), (.72, 74, 19, 0)]
    CHEST = [(.14, 78, 62, 0), (.25, 78, 68, 0), (.45, 74, 56, 0), (.74, 60, 27, 0)]
    HEAD = [(.13, 34, 30, 0), (.26, 36, 38, 0), (.48, 24, 22, 0), (.76, 10, 9, 0)]
    LEFT = [(.13, .66, -.70, .34, .40, -.72, .62, -4, 14), (.26, .56, -.78, .36, .28, -.88, .46, -4, 14),
            (.48, .72, -.62, .24, .52, -.44, .74, 0, 18), (.76, .48, -.82, .16, .32, -.66, .64, 4, 25)]
    RIGHT = [(.13, .80, -.34, -.40, .78, -.10, -.06, -4, 14), (.26, .84, -.26, -.44, .84, .02, -.06, -4, 14),
             (.48, .80, -.50, -.12, .66, -.20, .5, 0, 18), (.76, .50, -.85, -.06, .36, -.77, .46, 4, 25)]


class Sketchy(Landing):
    """Crooked: the board twitches under him, he tips over his toes, then his heels, and the arms save it."""
    name, duration = "land_sketchy", 1.05
    GIVE = [(.08, 7, 3), (.20, -8, -5), (.36, 6, 4), (.54, -4, -2.5), (.74, 1.5, 1)]
    HIPS = [(.10, .09, .655, -.03), (.20, .03, .63, .01), (.38, .17, .665, -.07), (.58, .075, .745, -.02), (.80, .10, .825, -.045)]
    PELVIS = [(.10, 84, 24, 4), (.20, 88, 30, 8), (.38, 70, 20, -6), (.58, 74, 21, 3), (.80, 71, 15, 0)]
    CHEST = [(.10, 84, 34, 8), (.22, 98, 42, 16), (.40, 54, 24, -14), (.60, 62, 30, 7), (.82, 54, 22, 0)]
    HEAD = [(.12, 40, 34, 4), (.24, 46, 38, 4), (.42, 20, 24, -3), (.62, 14, 14, 2), (.84, 8, 7, 0)]
    LEFT = [(.10, .9, .10, .30, .72, .55, .42, -6, 12), (.22, .78, .58, .24, .40, .86, .30, -8, 10), (.40, .88, -.44, .24, .76, -.24, .6, 0, 16),
            (.60, .86, -.10, .32, .72, .16, .6, -4, 16), (.82, .5, -.82, .18, .34, -.66, .64, 4, 25)]
    RIGHT = [(.10, .86, -.44, -.26, .80, -.34, .1, 0, 14), (.22, .72, -.64, -.28, .64, -.66, -.1, 2, 16), (.40, .84, .46, -.24, .52, .84, .06, -8, 10),
             (.60, .88, -.30, -.18, .76, -.02, .5, -2, 16), (.82, .5, -.85, -.06, .36, -.77, .46, 4, 25)]


SPEEDS = {"": 0., "_walk": 2.5, "_run": 7.}
# The way he goes, seen from the board: the heading of the nose from there.
WAYS = {"": 0, "_toe": -90, "_heel": 90}


class RunOut(Move):
    """Off the board and on over the ground, which is faster than his legs at first: four long steps, leaning, with the
    arms round for balance. The keys look where he goes; the board starts turned by `way` from there, and the game turns
    the body round within `TURN` seconds."""
    name, duration = "bail_run", 1.05
    PLANTS = (.20, .43, .66, .88)
    # Bail in the engine
    TURN, DOWN, SLOW, KEPT = .40, .30, .15, .5
    SPREAD = (-.17, .05, -.09, .08)

    def __init__(self, way, suffix=""):
        self.name, self.v, self.way = type(self).name + way + suffix, SPEEDS[suffix], WAYS[way]
        v, way, end = self.v, self.way, self.duration
        fast = min(v / 7, 1)
        times = np.linspace(0, end, 400)
        gone = np.concatenate([[0], np.cumsum([self.speed((a + b) / 2) * (b - a) for a, b in zip(times, times[1:])])])
        self.gone = lambda t: float(np.interp(t, times, gone)) if t <= end else gone[-1] + self.speed(end) * (t - end)
        p = self.PLANTS
        low, high = .80 + .02 * fast, .885 - .01 * fast
        self.hips = Curve([
            (0, .0, .80, -.03), (.07, -.02, .77, .0), (p[0], -.05, low - .03, -.02 * fast), (p[0] + .11, -.05, high, .02), (p[1], -.02, low, .01),
            (p[1] + .11, -.01, high, .03), (p[2], -.01, low + .03, .02), (p[2] + .11, .0, high + .01, .03), (p[3], .0, low + .06, .02), (end, .0, .90, .01)])
        side = lambda share: 80 * share + way * share
        lean = 8 + 20 * fast
        self.pelvis = Curve([
            (0, side(1), 18, 0), (.10, side(.86), 20, 0), (p[0], side(.5), 12 + lean * .6, 3), (p[1], side(.08), 10 + lean * .5, -3), (p[2], 3, 7 + lean * .4, 2),
            (p[3], -2, 5 + lean * .3, -1), (end, 0, 4 + lean * .25, 0)])
        self.chest = Curve([
            (0, side(.92), 30, 0), (.10, side(.74), 30, 4), (p[0], side(.34) - 6, 16 + lean, 8), (p[1], side(.02) + 9, 14 + lean, -6), (p[2], -7, 10 + lean * .7, 4),
            (p[3], 6, 7 + lean * .5, -2), (end, 0, 5 + lean * .35, 0)])
        self.head = Curve([
            (0, side(.45), 30, 0), (.12, side(.3), 30, 0), (p[0], side(.1), 20, 0), (p[1], 0, 16, 0), (end, 0, 7, 0)])
        self.knees = {side: Curve([(0, *STILL), (p[0], 0, 0, .6), (end, 0, 0, .6)]) for side in rig.SIDES}
        self.arms = {
            "Left": Curve([
                (0, .86, -.34, .24, .72, -.02, .62, 0, 18), (.12, .84, .36, .24, .55, .80, .3, -6, 12), (p[0] + .02, .80, .44, -.24, .68, .66, -.1, -6, 12),
                (p[1] - .07, .80, -.28, -.50, .74, -.26, -.2, 0, 16), (p[1] + .06, .72, -.58, .32, .52, -.06, .84, 0, 20), (p[2], .52, -.78, -.34, .40, -.56, .62, 2, 24),
                (p[3], .34, -.86, .36, .20, -.30, .92, 2, 24), (end, .28, -.93, -.08, .18, -.66, .70, 4, 24)]),
            "Right": Curve([
                (0, .88, -.30, .02, .78, .0, .5, 0, 18), (.12, .86, -.10, -.36, .84, .14, -.1, -2, 14), (p[0] + .02, .80, -.36, .44, .62, .10, .76, -2, 16),
                (p[1] - .07, .82, .34, .30, .58, .78, .3, -6, 12), (p[1] + .06, .82, -.26, -.46, .74, -.16, .0, 0, 16), (p[2], .46, -.74, .44, .26, -.10, .94, 2, 22),
                (p[3], .36, -.88, -.34, .24, -.62, .66, 4, 24), (end, .28, -.93, .10, .18, -.60, .76, 4, 24)])}
        # His stance on the board, seen from where he goes.
        x, z = [(r[0], r[1]) for r in (LANDED_FRONT, LANDED_BACK)], rig.rot("y", -way)
        places = [z @ np.array([a, 0, b]) for a, b in x]
        self.feet = {"Left": self.steps(places[0], 62 + way, .09, p[1::2], self.SPREAD[1::2]),
                     "Right": self.steps(places[1], 90 + way, .02, p[0::2], self.SPREAD[0::2])}

    def speed(self, t):
        return self.v * (1 - (1 - self.KEPT) * ease(t, self.SLOW, self.duration))

    def ground(self, t):
        return self.gone(t)

    def ahead(self, plants, i):
        """Seconds a foot is down before the body is over it; the first has to come from the board."""
        return min(contact(self.speed(plants[i])), .06 if plants[i] == self.PLANTS[0] else 1)

    def steps(self, start, heading, off, plants, sides):
        """From its place on the board over its plants on the ground. The ankle is a little behind the ball."""
        back = rig.turn(heading) @ np.array([0, 0, -.13])
        x, z = (start + back)[[0, 2]]
        turned = lambda w: heading * (1 - w)
        first, h = plants[0], self.ahead(plants, 0)
        # over the side of a board that is slow to go away
        over = .12 * (1 - min(self.v / 2.5, 1)) if self.way else 0
        down = self.ground(first) - self.ground(first - h) + over
        runs = [(-1, 0, "deck", Curve([(0, *(LANDED_FRONT if sides[0] > 0 else LANDED_BACK))])),
                (off, .03, "air", Curve([
                    (off - .03, x, .255, z, heading, 2, 0, 0), (off, x, .27, z, heading, 6, 0, 0), ((off + first - h) / 2 + .01, (x + sides[0]) / 2 * .9, .345, z * .5 + down * .3, turned(.5), 8, 0, 0),
                    (first - h - .03, sides[0], .20, down - .04, turned(.86), -8, 0, 4), (first - h, sides[0], .125, down - .02, turned(.92), -12 if self.v else 0, 0, 4)]))]
        for i, (p, side) in enumerate(zip(plants, sides)):
            h, ball = contact(self.speed(p)), self.ground(p) + .06 + over
            yaw, a = turned(.92) if i == 0 else 0, self.ahead(plants, i)
            last = i + 1 == len(plants)
            stays = self.v == 0 and last
            rows = [(p - a - .03, side, ball, .015, yaw, -12 if self.v else 0, 0, 4), (p - a, side, ball, 0, yaw, -10 if self.v else 0, 0, 3), (p - a * .4, side, ball, 0, yaw, 0, 0, 0)]
            if not stays:
                rows += [(p + h * .3, side, ball, 0, yaw, 12, 0, -10), (p + h, side, ball, 0, yaw, 44, 0, -30), (p + h + .04, side, ball, .02, yaw, 58, 0, -18)]
            runs.append((p - a, .03, "ground", Curve(rows)))
            if stays:
                break
            gone = p + h
            behind = -(self.ground(gone) - self.ground(p)) + .06 + over
            # the heel comes up behind, more at speed
            kick = min(.16 + .035 * self.v, .36)
            up = [(gone, side, .20, behind - .12, yaw, 54, 0, -14), (gone + .05, side, .24 + kick * .5, behind - .16, yaw * .6, 60, 0, 0)]
            if last:
                up += [(gone + .14, side, .22 + kick, behind * .5 - .12, 0, 50, 0, 0), (gone + .26, side, .22 + kick, .0, 0, 24, 0, 0)]
            else:
                q, k, t = plants[i + 1], contact(self.speed(plants[i + 1])), sides[i + 1]
                reach = self.ground(q) - self.ground(q - k) + over
                lands = q - k
                mid = gone + (lands - gone) * .55
                up += [(mid, (side + t) / 2, .20 + kick, .0, 0, 18, 0, 0), (lands - .04, t, .19, reach - .04, 0, -8, 0, 4), (lands, t, .125, reach - .02, 0, -10, 0, 4)]
            runs.append((gone + .02, .035, "air", Curve(up)))
        return runs

    def hover(self, t):
        return hover(t, lambda s: 1 - ease(s, 0, self.DOWN), 1.)

    def board(self, t):
        """Shot off to his heel side, or left behind when he goes over its side."""
        t = max(t - .02, 0)
        turned = rig.turn(self.way)
        kick = np.array([1.5, 0, 0]) if not self.way else np.array([0, 0, -.65 * self.v - 1.7])
        return rig.Board(kick * t, turned)

    def pose(self, body, t):
        board = super().pose(body, t)
        back = rig.rot("y", -float(-self.way * (1 - ease(t, 0, self.TURN)))) if self.way else np.eye(3)
        for bone in body.turns:
            body.turns[bone], body.places[bone] = back @ body.turns[bone], back @ body.places[bone]
        return rig.Board(back @ board.place, back @ board.turned)


class OffTheBoard(Move):
    """The board is somewhere else."""
    def hover(self, t):
        return 0.

    def board(self, t):
        return rig.Board((1.5, 0, 0), np.eye(3))


class GettingUp(OffTheBoard):
    """`HANDS`: where a wrist is, for the left side, and how much it goes there instead of where the arm's keys say."""
    HANDS = []

    def pose(self, body, t):
        board = super().pose(body, t)
        for side, m in rig.SIDES.items():
            row = self.hands[side](t)
            if row[3] > 0:
                self.reach(body, side, m, t, row[:3] * (m, 1, 1), row[3])
        return board

    def reach(self, body, side, m, t, goal, share):
        chest, a = body.turns["Spine2"], self.arms[side](t)
        r1, r2 = (np.linalg.norm(body.s.at(side + b) - body.s.at(side + c)) for b, c in (("ForeArm", "Arm"), ("Hand", "ForeArm")))
        own = lambda v: rig.unit(chest.T @ v * (m, 1, 1))
        for _ in range(3):
            start = body.places[side + "Arm"]
            way = goal - start
            d = min(np.linalg.norm(way), (r1 + r2) * .995)
            way = rig.unit(way)
            out = chest @ (np.array([m * .8, 0, -.6]))
            out = rig.unit(out - way * np.dot(out, way))
            along = (r1 * r1 - r2 * r2 + d * d) / (2 * d)
            joint = way * along + out * np.sqrt(max(r1 * r1 - along * along, 0))
            upper, fore = (rig.unit(rig.unit(u) * (1 - share) + own(v) * share) for u, v in ((a[:3], joint), (a[3:6], way * d - joint)))
            body.arm(side, upper, fore, (a[6], 0), a[7])

    @property
    def hands(self):
        return {side: Curve(self.HANDS) for side in rig.SIDES}


class Fall(OffTheBoard):
    """What his muscles go for while the physics has him: knees bent, arms out in front of the chest, head up."""
    name, duration, loop = "bail_fall", .7, True

    def __init__(self):
        n = self.duration
        self.hips = Curve([(0, 0, .72, 0)])
        self.pelvis, self.chest, self.head = Curve([(0, 0, 10, 0)]), Curve([(0, 0, 34, 0)]), Curve([(0, 0, 12, 0)])
        self.feet = {"Left": [(0, 0, "air", Curve([(0, .12, .20, -.06, 0, 20, 0, 0)]))], "Right": [(0, 0, "air", Curve([(0, -.12, .22, -.18, 0, 30, 0, 0)]))]}
        self.knees = {side: Curve([(0, 0, 0, .6)]) for side in rig.SIDES}
        self.arms = {
            "Left": Curve([(0, .62, -.30, .72, .24, .30, .92, -20, 10), (.35, .74, -.10, .64, .30, .46, .82, -20, 10)], n),
            "Right": Curve([(0, .74, -.10, .64, .30, .46, .82, -20, 10), (.35, .62, -.30, .72, .24, .30, .92, -20, 10)], n)}


STANDS = ((0, .93, 0), (0, 4, 0), (0, 5, 0), (0, 6, 0), (.20, -.95, -.10, .16, -.95, .22, 4, 24), (.24, -.95, -.05, .18, -.90, .34, 4, 24))


class GetUpFront(GettingUp):
    """From his belly, head ahead: presses up, pulls the right foot under him, stands."""
    name, duration = "get_up_front", 1.5
    HANDS = [(0, .36, .07, .28, 0), (.12, .33, .07, .22, 1), (.60, .30, .07, .26, 1), (.72, .30, .09, .27, 1), (.86, .30, .2, .27, 0)]

    def __init__(self):
        end = self.duration
        hips, pelvis, chest, head, left, right = STANDS
        self.hips = Curve([(0, 0, .13, -.30), (.15, 0, .14, -.30), (.42, 0, .31, -.34), (.66, -.02, .42, -.22), (.88, -.02, .52, -.10), (1.12, .0, .76, -.02), (1.34, 0, .91, 0), (end, *hips)])
        self.pelvis = Curve([(0, 0, 88, 0), (.15, 0, 86, 0), (.42, 0, 76, 0), (.66, -6, 62, 0), (.88, -6, 46, 0), (1.12, -2, 30, 0), (1.34, 0, 10, 0), (end, *pelvis)])
        self.chest = Curve([(0, 0, 86, 0), (.15, 0, 78, 0), (.42, 0, 68, 0), (.66, 4, 80, 0), (.88, 6, 64, 0), (1.12, 2, 36, 0), (1.34, 0, 12, 0), (end, *chest)])
        self.head = Curve([(0, 20, 78, 0), (.18, 8, 50, 0), (.42, 0, 34, 0), (.88, 0, 30, 0), (1.15, 0, 20, 0), (end, *head)])
        self.feet = {
            "Right": [(-1, 0, "air", Curve([
                (0, -.12, .12, -1.12, 0, 100, 0, 0), (.20, -.12, .12, -1.10, 0, 96, 0, 0), (.42, -.15, .16, -.82, 0, 82, 0, -20), (.56, -.17, .18, -.38, 2, 40, 0, -10), (.68, -.14, .12, -.08, 4, 4, 0, 0)])),
                (.68, .05, "ground", Curve([(.63, -.14, .05, 0, 6, 0, 0, 0), (end, -.10, .05, 0, 8, 0, 0, 0)]))],
            "Left": [(-1, 0, "air", Curve([
                (0, .12, .12, -1.12, 0, 100, 0, 0), (.20, .12, .12, -1.10, 0, 90, 0, -10), (.42, .13, .15, -.92, 0, 76, 0, -34), (.70, .12, .17, -.60, 0, 68, 0, -38), (.90, .11, .17, -.50, 0, 62, 0, -34),
                (1.04, .10, .20, -.24, 0, 36, 0, -12), (1.18, .10, .12, -.05, -3, 2, 0, 0)])),
                (1.18, .05, "ground", Curve([(1.13, .10, .08, 0, -4, 0, 0, 0), (end, .09, .08, 0, -4, 0, 0, 0)]))]}
        down = (0, -3, 0)
        self.knees = {"Right": Curve([(0, *down), (.30, *down), (.50, -.4, -1.2, 1), (.68, -.1, .3, .8), (end, 0, 0, .6)]),
                      "Left": Curve([(0, *down), (.42, *down), (.88, .1, -1.6, 1.2), (1.06, 0, -.3, 1), (1.2, 0, 0, .6), (end, 0, 0, .6)])}
        self.arms = {
            "Left": Curve([(0, .78, .10, -.38, .10, .60, .46, -50, 6), (.15, .70, -.30, -.46, .06, .28, .92, -60, 4), (.42, .36, -.28, .82, .10, .04, .96, -60, 4), (.64, .34, -.26, .82, .10, .0, .95, -50, 6),
                           (.82, .40, -.55, .66, .10, -.5, .84, -10, 16), (1.1, .36, -.86, .30, .16, -.62, .74, 2, 22), (end, *left)]),
            "Right": Curve([(0, .78, .10, -.38, .10, .60, .46, -50, 6), (.15, .70, -.30, -.46, .06, .28, .92, -60, 4), (.42, .36, -.28, .82, .10, .04, .96, -60, 4), (.66, .40, -.30, .78, .10, -.1, .95, -40, 8),
                            (.84, .42, -.66, .42, .0, -.72, .66, 0, 18), (1.1, .34, -.90, .16, .14, -.76, .62, 2, 22), (end, *right)])}


class GetUpBack(GettingUp):
    """From his back, feet ahead: sits up on his hands, pulls the feet in, rocks over them and stands."""
    name, duration = "get_up_back", 1.5
    HANDS = [(0, .45, .07, -.62, 0), (.16, .38, .07, -.68, 1), (.60, .34, .07, -.66, 1), (.68, .34, .12, -.6, .9), (.84, .36, .2, -.2, 0)]

    def __init__(self):
        end = self.duration
        hips, pelvis, chest, head, left, right = STANDS
        self.hips = Curve([(0, 0, .12, -.42), (.20, 0, .12, -.42), (.48, 0, .13, -.42), (.66, 0, .17, -.38), (.90, 0, .40, -.20), (1.10, 0, .66, -.06), (1.34, 0, .90, 0), (end, *hips)])
        self.pelvis = Curve([(0, 0, -88, 0), (.18, 0, -78, 0), (.48, 0, -34, 0), (.66, 0, -6, 0), (.90, 0, 38, 0), (1.10, 0, 36, 0), (1.34, 0, 10, 0), (end, *pelvis)])
        self.chest = Curve([(0, 0, -88, 0), (.18, 4, -60, 0), (.48, 6, -12, 0), (.66, 3, 18, 0), (.90, 0, 56, 0), (1.10, 0, 46, 0), (1.34, 0, 13, 0), (end, *chest)])
        self.head = Curve([(0, 0, -80, 0), (.16, 0, -36, 0), (.48, 0, 14, 0), (.90, 0, 30, 0), (end, *head)])
        def foot(m, t):
            x = .11 * m
            return [(-1, 0, "air", Curve([
                (0, x, .10, .39, 6 * -m, -66, 0, 0), (.20, x, .10, .38, 6 * -m, -50, 0, 0), (t - .10, x, .15, .22, 4 * -m, -14, 0, 0), (t, x, .115, .06, 4 * -m, 0, 0, 0)])),
                (t, .05, "ground", Curve([(t - .05, x, .19, 0, 5 * -m, 0, 0, 0), (1.0, x, .19, 0, 5 * -m, 0, 0, 0), (1.2, x, .19, 0, 5 * -m, 0, 0, 0), (end, x, .16, 0, 5 * -m, 0, 0, 0)]))]
        self.feet = {"Left": foot(1, .58), "Right": foot(-1, .50)}
        up = (0, 2, .3)
        self.knees = {side: Curve([(0, *up), (.6, *up), (.9, .15 * m, .4, .8), (1.2, 0, 0, .6), (end, 0, 0, .6)]) for side, m in rig.SIDES.items()}
        arm = lambda m, last: Curve([
            (0, .80, -.50, -.10, .70, -.66, .05, 0, 20), (.18, .66, -.52, -.52, .44, -.80, -.16, 0, 14), (.48, .44, -.62, -.66, .36, -.86, -.32, -40, 6), (.64, .42, -.74, -.40, .30, -.84, -.1, -30, 8),
            (.88, .34, -.52, .78, .16, -.14, .95, 0, 16), (1.10, .36, -.72, .56, .18, -.34, .9, 0, 20), (1.34, .28, -.93, .10, .18, -.84, .46, 4, 24), (end, *last)])
        self.arms = {"Left": arm(1, left), "Right": arm(-1, right)}


MOVES = {m.name + end: lambda m=m, t=t: m(t) for m in (Soft, Hard, Sketchy) for end, t in (("", Ollie), ("_low", Low))}
MOVES |= {f"{RunOut.name}{w}{s}": lambda w=w, s=s: RunOut(w, s) for w in WAYS for s in SPEEDS}
MOVES |= {m.name: m for m in (Fall, GetUpFront, GetUpBack)}
