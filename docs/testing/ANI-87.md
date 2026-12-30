# ANI-87: the Quaternius parkour clips stand upright

The clip loader played a glTF clip on top of the bone's rest turn, which each glTF key already holds. The six clips in the
Animation area were built from such a file. GLB clips you import were read the same way, so they are fixed too.

## Steps

1. **File > New Project**, template **Feature Showcase**. Open the `FeatureShowcase` scene and press **Play**.
2. In the legend open **Characters** and click **Animation**. Look at the six characters of the front row.
   - Expected, left to right: "Climb up 1 m" pulls itself up, "Jump: start" crouches and pushes off, "Jump: in air" hangs with
     its head up, "Jump: land" lands and stands up, "Roll" goes over its head and stands up again, "Idle" stands and breathes.
   - Expected: nobody lies folded on the ground or stands on their head, except "Roll" for a moment.

## Automated

`ParkourClipsTest`: the idle stands on its own skeleton as loaded from the GLB, and on the default character as shipped; the climb
and the jumps keep the head over the hips; the roll starts and ends upright. The idle and climb tests failed on the old clips.

## Where the clips are used

| Clips | Used by | Changed |
|---|---|---|
| `ParkourClimbUp1m`, `ParkourJumpStart`, `ParkourJumpLoop`, `ParkourJumpLand`, `ParkourRoll`, `ParkourIdle` | the Feature Showcase's Animation area only | yes, built again |
| `parkour_crouch_idle`, `parkour_crouch_walk` | `skater.controller.json` | same pose (under 0.07 degrees), built again from a plain glTF source |
| `combat_*` | `humanoid.controller.json` | same pose (under 0.07 degrees), built again from a plain glTF source |

The Parkour template, the traversal moves and the skater use the Mixamo clips (`Parkour/Mixamo/`), which were right.

## Pictures

In `ANI-87/`: `animation.jpg` (the roller, bottom right, is getting up at the end of its roll) and `roll-dive.jpg` (its dive).
The old poses are in `SMP-84/animation.jpg`.
