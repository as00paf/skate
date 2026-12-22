#!/usr/bin/env python3
"""
Builds assets/Animations/Parkour/QuaterniusCrouch.glb (ANI-74) from the free "Standard" edition of Quaternius'
Universal Animation Library 1 (CC0 1.0, https://quaternius.com). Run it again when the clip list changes:

    python3 -I tools/scripts/quaternius_crouch.py UAL1_Standard.glb out.glb

The input is the in-place GLB export (not "_RM") from the zip's Unreal-Godot folder: locomotion moves the body, so
the clips must not. The output is made as the combat file is (see quaternius_combat.py), with only the clips in
CLIPS, in this order (`CrouchClips.SPECS` matches them by position).

Dependencies: Python 3 and the `quaternius_parkour` module beside this script (its `build`).
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import quaternius_parkour  # noqa: E402

CLIPS = [
    (0, "Crouch_Idle_Loop"),
    (0, "Crouch_Fwd_Loop"),
]

if __name__ == "__main__":
    quaternius_parkour.build([sys.argv[1]], CLIPS, sys.argv[2],
                             "tools/scripts/quaternius_crouch.py (ANI-74) from Quaternius UAL 1 Standard, CC0 1.0",
                             bind_relative=True)
