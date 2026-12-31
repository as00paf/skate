#!/usr/bin/env python3
"""
Builds the FPS arena's assault rifle, submachine gun and shotgun (src/main/resources/templates/fps/models/*.glb) from
the CC0 1.0 "Ultimate Guns Pack" by Quaternius, credited in THIRD_PARTY_NOTICES.md. Each OBJ becomes one GLB with a
flat colour per material, its barrel turned to +Z (the engine's forward) and scaled to metres.

Needs python3 only, and the download named in THIRD_PARTY_NOTICES.md, unzipped to a folder of its own:

    python3 -I tools/scripts/quaternius_guns.py <guns folder> src/main/resources/templates/fps/models
"""
import importlib.util
import os
import sys

spec = importlib.util.spec_from_file_location(
    "quaternius_racing", os.path.join(os.path.dirname(os.path.abspath(__file__)), "quaternius_racing.py"))
racing = importlib.util.module_from_spec(spec)
spec.loader.exec_module(racing)

# output name: (model of the pack, metres per unit)
GUNS = {
    "AssaultRifle": ("AssaultRifle_2", 0.16),
    "Smg": ("SubmachineGun_3", 0.15),
    "Shotgun": ("Shotgun_3", 0.17),
}


def barrel_forward(v):
    """The pack's barrels point along +X: a quarter turn about Y brings them to +Z."""
    return -v[2], v[1], v[0]


def turned(faces, scale):
    return [[(tuple(c * scale for c in barrel_forward(p)), barrel_forward(n)) for p, n in face] for face in faces]


def main():
    folder, out = sys.argv[1:]
    for name, (model, scale) in GUNS.items():
        objects, palette = racing.read(folder, model)
        parts = {key: turned(faces, scale) for key, faces in racing.merged(objects).items()}
        racing.write(os.path.join(out, name + ".glb"), name, parts, palette)
        low, high = racing.bounds(parts)
        print("  %.3f %.3f %.3f to %.3f %.3f %.3f" % (*low, *high))


if __name__ == "__main__":
    main()
