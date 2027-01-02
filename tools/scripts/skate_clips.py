"""Builds James's skate clips: the .skanim files from the keys in skate_clips_moves.py,
skate_clips_tricks.py, skate_clips_turns.py, skate_clips_balance.py, skate_clips_feet.py,
skate_clips_landings.py and skate_clips_grabs.py, and pictures of them.

The board is a part of each clip, as the track `Mount`.

Usage: (needs numpy and skate_clips_rig.py, skate_clips_motion.py, skate_clips_moves.py, skate_clips_tricks.py,
skate_clips_turns.py, skate_clips_balance.py, skate_clips_feet.py, skate_clips_landings.py, skate_clips_grabs.py, skate_clips_skin.py; Blender 5.2 and skate_clips_pictures.py for pictures)

    blender --background --factory-startup --python-exit-code 1 --python tools/scripts/skate_clips.py -- [names]
        [--out DIR] [--pictures DIR] [--every SECONDS] [--from T] [--to T] [--views side,front,feet]

The clips go to assets/Animations/Skate. Without --pictures this is enough:

    uv run --no-project --with numpy python tools/scripts/skate_clips.py

It also says where a leg cannot reach. Check the result with skate_clips_overlap.py.
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.dont_write_bytecode = True
import numpy as np

import skate_clips_balance as balance
import skate_clips_feet as feet
import skate_clips_grabs as grabs
import skate_clips_landings as landings
import skate_clips_motion as motion
import skate_clips_moves as moves
import skate_clips_rig as rig
import skate_clips_skin as skins
import skate_clips_tricks as tricks
import skate_clips_turns as turns

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
MODELS = os.path.join(ROOT, "assets", "Models")
JAMES = os.path.join(MODELS, "james.glb")
SHIPPED = os.path.join(ROOT, "assets", "Animations", "Skate")

# Projects made before ANI-99 have their own controller, which finds the push by this name.
NAMES = {"skate_push": "push"}

# skate_ollie is the older clip, without a board; the tricks that turn the board by code still use it.
FILES = {"ollie": "ollie_pop"}
ENDS = {"ollie": "", "low": "_low"}
MOVES = moves.MOVES | tricks.TRICKS | turns.TURNS | balance.MOVES | feet.MOVES | landings.MOVES | grabs.MOVES


def check(move, skeleton):
    for i in range(int(move.duration * motion.FPS) + 1):
        body = rig.Body(skeleton)
        t = i / motion.FPS
        move.pose(body, t)
        if body.short > .001:
            print(f"{move.name} {t:.3f} s: a leg is {body.short * 100:.1f} cm too short")
        if body.short_arm > .001 or body.twist > 100:
            print(f"{move.name} {t:.3f} s: an arm is {body.short_arm * 100:.1f} cm too short, turned {body.twist:.0f} degrees")


def write(move, skeleton, out):
    """The tricks share the crouch and the landing, cut from the ollie."""
    whole = move.duration
    if isinstance(move, tricks.Trick):
        pop, land = move.marks.get("pop", 0.), move.marks["land"]
        ends = lambda low: [(f"skate_crouch{low}", 0., move.marks["snap"], ("crouch", "snap"), False), (f"skate_land{low}", land, whole, (), False)]
        parts = [] if move.name == "low" else [(f"skate_{FILES.get(move.name, move.name)}", pop, land, ("pop", "flick", "catch", "land"), False)]
        if move.name in ENDS:
            parts += ends(ENDS[move.name])
    elif move.name == "brake":
        parts = [("skate_brake_in", 0., move.DRAG, (), False), ("skate_brake", move.DRAG, move.LIFT, ("drag",), True),
                 ("skate_brake_out", move.LIFT, whole, (), False)]
    else:
        parts = [(f"skate_{move.name}", 0., whole, None, move.loop)]
    for name, start, end, marks, loop in parts:
        path = os.path.join(out, name + ".skanim")
        clip = motion.bake(move, skeleton, start, end, NAMES.get(name, name), loop, marks)
        motion.save(path, clip)
        print(f"{path}: {clip['duration']:.3f} s, {os.path.getsize(path) // 1024} KB")


def main():
    args = argparse.ArgumentParser()
    args.add_argument("names", nargs="*")
    args.add_argument("--out", default=SHIPPED)
    args.add_argument("--pictures")
    args.add_argument("--every", type=float, default=.05)
    args.add_argument("--from", dest="start", type=float, default=0.)
    args.add_argument("--to", dest="end", type=float)
    args.add_argument("--views", default="side,front,feet")
    args.add_argument("--width", type=int, default=300)
    a = args.parse_args(sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else sys.argv[1:])
    os.makedirs(a.out, exist_ok=True)
    skeleton = rig.Skeleton(JAMES)
    found, deck = skins.parts(JAMES, skeleton.rest), skins.Deck(os.path.join(MODELS, "skateboard.obj"))
    shoes = {side: skins.Shoe(side, skeleton, found) for side in rig.SIDES}
    for name in a.names or MOVES:
        move = MOVES[name]().wear(shoes, deck)
        check(move, skeleton)
        write(move, skeleton, a.out)
        if a.pictures:
            import skate_clips_pictures as pictures
            times = np.arange(a.start, (a.end or move.duration) + 1e-6, a.every)
            pictures.shoot(move, skeleton, JAMES, times, a.views.split(","), a.pictures, a.width)


main()
