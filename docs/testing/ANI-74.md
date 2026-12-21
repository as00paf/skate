# ANI-74: Parkour clips for the GPL-104 moves

## What changed (part 1: crouch)

- Crouch idle and crouch walk play real clips: `parkour_crouch_idle` and `parkour_crouch_walk`, retargeted onto James
  from Quaternius' Universal Animation Library 1 (CC0, in-place export; `tools/scripts/quaternius_crouch.py`,
  `CrouchClips`). The hips are lowered so the feet stand on the floor; the clips play in place (locomotion moves the
  body).
- On-foot locomotion maps `CROUCH_IDLE` to `crouch_idle` and `CROUCH_WALK` to `crouch_walk` by default
  (`LocomotionConfig.DEFAULT_ANIMATIONS`); the Parkour template's runner carries both clips.

## Steps

1. Create a **new** project from the **Parkour** template (older projects keep their old clip list) and press
   **Play**.
2. Hold **Left Ctrl** while standing. Check: the runner crouches (knees bent, hips low, feet on the floor) and breathes
   in the crouch; he does not keep the standing idle.
3. Keep **Left Ctrl** held and hold **W**. Check: he walks forward crouched, with a crouched stride, feet on the floor,
   no sliding.
4. Release **Left Ctrl**. Check: he stands up and walks normally.

## Not done yet: clips the human must download from Mixamo

Slide, crawl, balance, pole climb, pole slide, monkey bars and the side wall run (left and right) need Mixamo clips.
None of the free libraries in the repo or on this machine have them. Download each on mixamo.com with **FBX Binary,
Without Skin, 30 fps, In Place checked** (when the clip offers it), on the default Mixamo character (James is on that
rig). Save them into `~/mixamo/parkour/` under these file names:

| Move | Search Mixamo for | Save as |
|---|---|---|
| Slide (run into Ctrl) | "running slide" / "slide" | `Running Slide.fbx` |
| Crawl | "crawl" (a forward crawl on hands and knees) | `Crawling.fbx` |
| Balance (narrow beam) | "balance" / "walking on beam" | `Balance Walk.fbx` |
| Pole climb | "climbing rope" / "pole climb" | `Pole Climb.fbx` |
| Pole slide (down a pole) | "sliding down pole" / "climbing down rope" | `Pole Slide.fbx` |
| Monkey bars | "monkey bars" / "hanging" (hand over hand) | `Monkey Bars.fbx` |
| Side wall run, wall on the right | "wall run" | `Wall Run Right.fbx` |
| Side wall run, wall on the left | "wall run", or the same clip with **Mirror** checked | `Wall Run Left.fbx` |

Then tell the lead; skate-animation adds the specs, runs `tools/scripts/mixamo_parkour.sh` and maps the moves.

## Run by the agent (2026-12-21)

- Headless: `CrouchClipsTest` (built from the source, loop, in place, the lower foot on the floor and hips at least
  0.2 m down at four times through each clip, the locomotion keys find these clips), `ParkourTemplateTest` (the
  runner's crouch requests find the crouch clips, idle still finds `idle_0`), `PostureTest`.
- Run lane, a new Parkour project, input `docs/testing/ANI-74-crouch.jsonl` (crouch from frame 30, forward from frame
  300; job `20261221-172125-animation-33c3`): at 18 s the runner stands crouched in place, at 30 s he walks crouched
  with his feet on the floor.
