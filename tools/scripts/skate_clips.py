"""Builds James's skate clips: the .skanim files from the keys in skate_clips_moves.py, and pictures of them.

The board is a part of each clip, as the track `Mount`.

Usage: (needs numpy and skate_clips_rig.py, skate_clips_motion.py, skate_clips_moves.py, skate_clips_skin.py;
Blender 5.2 and skate_clips_pictures.py for pictures)

    blender --background --factory-startup --python-exit-code 1 --python tools/scripts/skate_clips.py -- [names]
        [--out DIR] [--pictures DIR] [--every SECONDS] [--from T] [--to T] [--views side,front,feet]

The clips go to docs/testing/ANI-91 until the skate set takes them; the crouch of every trick already goes to
assets/Animations/Skate, without the board. Without --pictures `uv run --no-project --with numpy
python tools/scripts/skate_clips.py` is enough. It also says where a leg cannot reach.
Check the result with skate_clips_overlap.py.
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
sys.dont_write_bytecode = True
import numpy as np

import skate_clips_motion as motion
import skate_clips_moves as moves
import skate_clips_rig as rig
import skate_clips_skin as skins

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
MODELS = os.path.join(ROOT, "assets", "Models")
JAMES = os.path.join(MODELS, "james.glb")
SHIPPED = os.path.join(ROOT, "assets", "Animations", "Skate")


def check(move, skeleton):
    for i in range(int(move.duration * motion.FPS) + 1):
        body = rig.Body(skeleton)
        t = i / motion.FPS
        move.pose(body, t)
        if body.short > .001:
            print(f"{move.name} {t:.3f} s: a leg is {body.short * 100:.1f} cm too short")


def report(path, clip):
    motion.save(path, clip)
    print(f"{path}: {clip['duration']:.3f} s, {os.path.getsize(path) // 1024} KB")


def write(move, skeleton, out):
    if move.name == "kickflip":
        pop, land = move.marks["pop"], move.marks["land"]
        crouch = motion.bake(move, skeleton, 0., move.marks["snap"], "skate_crouch", marks=("crouch", "snap"), carries=False)
        report(os.path.join(SHIPPED, "skate_crouch.skanim"), crouch)
        parts = [("skate_kickflip_crouch", 0., pop, ("crouch", "snap")),
                 ("skate_kickflip", pop, land, ("pop", "flick", "catch", "land")), ("skate_kickflip_land", land, move.duration, ())]
    else:
        parts = [(f"skate_{move.name}_regular", 0., move.duration, None)]
    for name, start, end, marks in parts:
        report(os.path.join(out, name + ".skanim"), motion.bake(move, skeleton, start, end, name, marks=marks))


def main():
    args = argparse.ArgumentParser()
    args.add_argument("names", nargs="*")
    args.add_argument("--out", default=os.path.join(ROOT, "docs", "testing", "ANI-91", "Assets", "Animations"))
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
    for name in a.names or moves.MOVES:
        move = moves.MOVES[name]().wear(shoes, deck)
        check(move, skeleton)
        write(move, skeleton, a.out)
        if a.pictures:
            import skate_clips_pictures as pictures
            times = np.arange(a.start, (a.end or move.duration) + 1e-6, a.every)
            pictures.shoot(move, skeleton, JAMES, times, a.views.split(","), a.pictures, a.width)


main()
