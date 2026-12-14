#!/usr/bin/env python3
"""
Builds assets/Animations/Combat/QuaterniusCombat.glb (ANI-57) from the free "Standard" edition of Quaternius'
Universal Animation Library 1 (CC0 1.0, https://quaternius.com). Run it again when the clip list changes:

    python3 -I tools/scripts/quaternius_combat.py UAL1_Standard_RM.glb out.glb

The input is the root-motion ("_RM") GLB export from the zip's Unreal-Godot folder. The output is made the same way
as the parkour file (see quaternius_parkour.py): the mannequin mesh and skin, Mixamo-style bone names, the root's
movement folded into the hips, and only the clips in CLIPS, in this order (`CombatClips.SPECS` matches them by
position). Unlike the parkour file, its rotation keys are relative to the rest pose (`bind_relative`), as the engine
plays them.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import quaternius_parkour  # noqa: E402

CLIPS = [
    (0, "Pistol_Aim_Neutral"),
    (0, "Pistol_Aim_Up"),
    (0, "Pistol_Aim_Down"),
    (0, "Pistol_Shoot"),
    (0, "Punch_Cross"),
    (0, "Hit_Chest"),
    (0, "Death01"),
]

if __name__ == "__main__":
    quaternius_parkour.build([sys.argv[1]], CLIPS, sys.argv[2],
                             "tools/scripts/quaternius_combat.py (ANI-57) from Quaternius UAL 1 Standard, CC0 1.0",
                             bind_relative=True)
