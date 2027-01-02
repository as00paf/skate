"""Builds our own parkour clips, .skanim files from the keys below, and pictures of them. He holds a given edge.

Usage: (needs numpy, parkour_clips_rig.py, parkour_clips_hops.py, parkour_clips_get_down.py, parkour_clips_wall_side.py,
parkour_clips_hang.py, skate_clips_rig.py, skate_clips_motion.py, skate_clips_skin.py; Blender 5.2 and
parkour_clips_pictures.py for pictures)

    blender --background --factory-startup --python-exit-code 1 --python tools/scripts/parkour_clips.py -- [names]
        [--out DIR] [--edge Y,Z] [--spread M] [--strips FILE.jpg] [--times T,T,...] [--width PIXELS]

Without --strips `uv run --no-project --with numpy python tools/scripts/parkour_clips.py` is enough. It says how far the
wrists are from the edge while they hold it, which limb cannot reach, and how deep the skin of Jimbo and James goes into the
wall. The default edge is where the game's hang has it: 2 m over the feet, 0.3 m in front of them.
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.dont_write_bytecode = True
import numpy as np

import parkour_clips_get_down as down
import parkour_clips_hang as hang
import parkour_clips_hops as hops
import parkour_clips_rig as climb
import parkour_clips_wall_side as wall_side
import skate_clips_motion as motion
import skate_clips_rig as rig
import skate_clips_skin as skins
from skate_clips_motion import Curve

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
MODELS = {name: os.path.join(ROOT, "assets", "Models", name.lower() + ".glb") for name in ("Jimbo", "James")}


class JumpBack(climb.Climb):
    """Off a ledge or a wall: he looks over his right shoulder, the legs coil, the right knee opens, the lower left foot
    drives, the hips lead half a turn and the hands come up in front, ready to catch. In the air he is thrown as the game
    throws him: 4 m/s away and 3.5 m/s up."""
    name, duration = "parkour_jump_back", .8
    own = hang.Hang.own
    COILED, RIGHT_OFF, LEFT_OFF, OFF, READY = .085, 6 / motion.FPS, 8 / motion.FPS, .2, .56
    marks = {"push": COILED, "off": OFF, "ready": READY}
    held = {"RightHand": [(0, RIGHT_OFF)], "LeftHand": [(0, LEFT_OFF)], "RightFoot": [(0, .13)], "LeftFoot": [(0, OFF)]}

    def __init__(self, edge, shoes):
        super().__init__(edge, shoes)
        end = self.duration
        self.hips = Curve([(0, 0, 1.06, .05), (.045, 0, 1.07, -.015), (self.COILED, 0, 1.092, -.06), (.11, -.004, 1.122, -.074), (.155, -.01, 1.18, -.168)]
                          + climb.thrown(self.OFF, (-.015, 1.32, -.30), (0, 3.5, -4.), end))
        self.tip = Curve([(0, 0), (self.COILED, -4), (.12, -2), (self.OFF, 22), (.34, 18), (self.READY, 8), (end, 6)])
        self.pelvis = Curve([(0, 0, 4, 0), (self.COILED, 10, -8, 0), (.14, 30, -6, 0), (self.OFF, 62, 0, 0), (.3, 125, 4, 0),
                             (.42, 172, -4, 0), (.52, 181, -8, 0), (end, 180, -6, 0)])
        self.chest = Curve([(0, 0, 4, 0), (self.COILED, 5, 21, 0), (.11, 9, 19, 0), (.145, 17, 9, 0), (self.OFF, 42, 2, 0), (.3, 102, 8, 0),
                            (.42, 156, 10, 0), (.54, 180, 8, 0), (end, 180, 6, 0)])
        self.head = Curve([(0, 0, -8, 0), (self.COILED, 42, 2, 0), (self.OFF, 98, 4, 0), (.3, 152, 2, 0), (.42, 178, 0, 0),
                           (end, 180, -2, 0)])
        self.feet = {
            "Left": [(0, 0, "wall", Curve([(0, .14, .44, 0, 16, -48, 0, 16), (.06, .14, .67, 0, 18, -50, 0, 14),
                                          (.14, .14, .67, 0, 18, -46, 0, 20), (self.OFF, .14, .655, 0, 20, -14, 0, 38)])),
                     (.30, .10, "hips", Curve([(.2, .12, -.70, .05, 0, 30, 0, 5), (.3, .13, -.66, -.22, 0, 48, 0, 0),
                                               (.42, .12, -.58, -.12, 0, 40, 0, 0), (self.READY, .12, -.60, .16, 0, 12, 0, -4),
                                               (end, .12, -.66, .17, 0, 8, 0, -6)]))],
            "Right": [(0, 0, "wall", Curve([(0, -.16, .50, 0, -20, -48, 0, 16), (.065, -.16, .82, 0, -26, -50, 0, 12),
                                            (.13, -.16, .82, 0, -26, -44, 0, 18)])),
                      (.23, .10, "hips", Curve([(.13, -.18, -.40, .24, -10, 20, 0, 0), (.26, -.19, -.42, .24, -12, 24, 0, 0),
                                                (.4, -.15, -.44, .26, -8, 22, 0, 0), (self.READY, -.13, -.46, .32, -4, 2, 0, -8),
                                                (end, -.13, -.58, .30, -4, 2, 0, -8)]))],
        }
        self.knees = {"Left": Curve([(0, 1, .1, .6), (self.COILED, 1.2, .2, .4), (.13, 1.1, .2, .5), (self.OFF, .5, .2, 1), (.4, .15, 0, 1)]),
                      "Right": Curve([(0, -1, .1, .55), (self.COILED, -1, .3, .7), (self.OFF, -.7, .3, 1), (.4, -.25, .1, 1)])}
        on = (0, 0, 0, 12, 16, 1, 13)
        lifted = lambda let_go: Curve([(0, *on), (let_go, *on), (let_go + .035, 0, .05, -.09, 6, 42, 1, 16), (let_go + .07, 0, .07, -.2, 0, 50, 1, 18)])
        ready = (.20, .20, .35, 8, 50, 1, 9)
        self.hands = {
            "Left": [(0, 0, "edge", lifted(self.LEFT_OFF)),
                     (self.LEFT_OFF + .19, .19, "chest", Curve([(.14, .22, .06, .36, 0, 10, .5, 16), (.28, .17, -.02, .34, 20, 10, .4, 20),
                                                               (.40, .16, .02, .33, 14, 24, .7, 18), (self.READY, *ready), (end, .2, .22, .34, 8, 52, 1, 8)]))],
            "Right": [(0, 0, "edge", lifted(self.RIGHT_OFF)),
                      (self.RIGHT_OFF + .19, .19, "chest", Curve([(.11, .30, .02, .26, 0, 10, .4, 18), (.24, .31, -.14, .16, 0, 0, .2, 24),
                                                                 (.38, .25, -.06, .28, 6, 18, .6, 20), (self.READY, *ready),
                                                                 (end, .2, .22, .34, 8, 52, 1, 8)]))],
        }
        self.elbows = {"Left": Curve([(0, .55, -1, -.35)]), "Right": Curve([(0, .55, -1, -.35)])}


MOVES = {"jump_back": JumpBack, "braced_hang": hang.Hang, "braced_shimmy_right": hang.Shimmy,
         "braced_shimmy_left": lambda *a: climb.Mirrored(hang.Shimmy(*a), "parkour_braced_shimmy_left"), "hop_up": hops.HopUp, "hop_beside_right": hops.HopBeside,
         "hop_beside_left": lambda *a: climb.Mirrored(hops.HopBeside(*a), "parkour_hop_beside_left"),
         "get_down": lambda *a: down.GetDown(down.ToHang(*a), "parkour_get_down"),
         "get_down_ladder": lambda *a: down.GetDown(down.ToLadder(*a), "parkour_get_down_ladder"),
         "wall_side_right": wall_side.WallSide,
         "wall_side_left": lambda *a: climb.Mirrored(wall_side.WallSide(*a), "parkour_wall_side_left")}


def worlds(move, skeleton, t):
    """{bone: its 4x4 place} at a time, and the body."""
    body = rig.Body(skeleton)
    move.pose(body, t)
    out = {}
    for n in skeleton.names:
        m, up = np.eye(4), skeleton.parent[n]
        if n in body.turns:
            m[:3, :3], m[:3, 3] = body.turns[n] @ skeleton.rest[n][:3, :3], body.places[n]
        else:
            m = out[up] @ skeleton.bind[n]
        out[n] = m
    return out, body


def check(move, skeleton, skin):
    """In the space the move was made in: see parkour_clips_rig.Wrapped."""
    shown, off, deep = getattr(move, "shown", move), {}, {}
    for i in range(int(move.duration * 120) + 1):
        t = i / 120
        world, body = worlds(move, skeleton, t)
        for side in rig.SIDES:
            if move.holds(side + "Hand", t):
                off[side] = max(off.get(side, 0), np.linalg.norm(world[side + "Hand"][:3, 3] - move.grip(side, t)))
        if body.short > .001:
            lacking = ", ".join(f"{n} {v * 100:.1f} cm" for n, v in move.missing.items() if v > .001 and move.holds(n, t))
            print(f"{move.name} {t:.3f} s: too short: {lacking}")
        seen = worlds(shown, skeleton, t)[0] if shown is not move else world
        for who, parts in skin.items():
            for p in parts:
                v = p.pose(seen)
                into = max(np.minimum(v[:, 2] - face, np.minimum(top - v[:, 1], v[:, 1] - low)).max() for low, top, face in shown.solids())
                key = who + (" hands" if "hand" in p.name else "")
                if into > deep.get(key, (0,))[0]:
                    deep[key] = (into, p.name, round(t, 3))
    print(f"{move.name}: wrists at most {max(off.values()) * 100:.2f} cm off the edge; deepest in the wall:",
          ", ".join(f"{w} {d * 100:.1f} cm ({n}, {t} s)" for w, (d, n, t) in deep.items()))


def ik_keys(spans, duration):
    """1 while it holds, and 0.05 s to get there and away."""
    keys = []
    for a, b in spans:
        keys += [(a - .05, 0.)] * (a > 0) + [(a, 1.), (b, 1.)] + [(b + .05, 0.)] * (b < duration)
    return ([(0., 0.)] if keys[0][0] > 0 else []) + keys


def bake(move, skeleton):
    """Without the board, and with the weights of the move's `limbs` for the engine's IK. A loop has them on all along: on a
    wall the engine finds out by itself which limb holds (LimbGrip)."""
    clip = motion.bake(move, skeleton)
    clip["tracks"] = [t for t in clip["tracks"] if t["bone"] != "Mount"]
    limbs = [side + limb for limb in move.limbs for side in rig.SIDES]
    for limb in limbs:
        keys = [(0., 1.), (move.duration, 1.)] if move.loop else move.weights or ik_keys(move.held[limb], move.duration)
        clip["ikCurves"].append({"chain": limb[:-4] + " " + limb[-4:].lower(), "smooth": True, "keys": [{"time": round(float(t), 5), "weight": w} for t, w in keys]})
    clip["ikCurves"] += [{"chain": n, "smooth": True, "keys": [{"time": t, "weight": 0.} for t in (0., move.duration)]} for n in move.own]
    return clip


def main():
    args = argparse.ArgumentParser()
    args.add_argument("names", nargs="*")
    args.add_argument("--out", default=os.path.join(ROOT, "assets", "Animations", "Parkour"))
    args.add_argument("--edge", default="2,0.3")
    args.add_argument("--spread", type=float, default=.25)
    args.add_argument("--strips")
    args.add_argument("--times", default="0,0.085,0.14,0.2,0.28,0.38,0.5,0.7")
    args.add_argument("--width", type=int, default=300)
    a = args.parse_args(sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else sys.argv[1:])
    skeleton = rig.Skeleton(MODELS["James"])
    skin = {who: skins.parts(path, skeleton.rest) for who, path in MODELS.items()}
    shoes = {side: skins.Shoe(side, skeleton, skin["James"]) for side in rig.SIDES}
    edge = climb.Edge((0, *map(float, a.edge.split(","))), a.spread)
    for name in a.names or MOVES:
        move = MOVES[name](edge, shoes)
        check(move, skeleton, skin)
        clip = bake(move, skeleton)
        path = os.path.join(a.out, clip["name"] + ".skanim")
        motion.save(path, clip)
        print(f"{path}: {clip['duration']:.3f} s, {os.path.getsize(path) // 1024} KB")
        if a.strips:
            import parkour_clips_pictures as pictures
            pictures.strips(getattr(move, "shown", move), skeleton, MODELS, worlds, [float(t) for t in a.times.split(",")], a.strips, a.width)


if __name__ == "__main__":
    main()
