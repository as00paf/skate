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

## What changed (part 2: slide, crawl, balance, side wall run)

- Five Mixamo clips from the human's downloads (`~/mixamo/parkour/`), built by `tools/scripts/mixamo_parkour.sh`
  (`MixamoParkourClips`), all played in place (gameplay moves the body):
  - `parkour_run_slide` (`Running Slide.fbx`, the run-in cut): a low knee slide with one hand down, then up again.
  - `parkour_crawl` (`crawl.fbx`, loop): on hands and knees, low to the floor.
  - `parkour_balance` (`Walking_balanced.fbx`, loop): a careful walk with the arms out.
  - `parkour_wall_run_right` (`Wall Run.fbx`) and `parkour_wall_run_left` (`Wall Run_left.fbx`): onto the wall, two
    steps along it, off. Their hips keep one height, because gameplay already lifts the body.
- On-foot locomotion maps `SLIDE` to `run_slide`, `CRAWL` to `crawl` and `BALANCE` to `balance` by default
  (`LocomotionConfig.DEFAULT_ANIMATIONS`, and the bundled `skater.character.json`). The skater's
  `skater.controller.json` has a `run_slide`, `crawl` and `balance` state for them, so the on-foot skater plays them too.
- Traversal maps `WALL_RUN_SIDE` (the wall on the right) to `wall_run_right` and `WALL_RUN_SIDE_LEFT` to
  `wall_run_left`; both are out of `TraversalComponent.UNCLIPPED`. The Parkour runner carries the five clips.
- The re-downloaded `Rope Swinging`, `Run And Swing` and `Climbing Ladder` (`(NewAnimations4)`) have the same motion
  and root path as the shipped ones; neither version is In Place, so the shipped clips stay. `Texting While Standing`
  is not used: a phone idle does not suit the runner.

## What changed (part 3: monkey bars, the human's choice)

- Monkey bars play `parkour_monkey_bars`, cut from `Run And Swing.fbx` (the `(NewAnimations4)` copy has the same
  motion; the original is used): the hang on the bar from 42 to 56 % of the source, played forward then backward
  so the loop has no seam, slowed to a 1.7 s swing, in place, both hands held on the bar by IK. Traversal maps `BARS`
  to `monkey_bars`; monkey bars are out of `TraversalComponent.UNCLIPPED`.
- Pole climb and pole slide stay in `UNCLIPPED` until the human finds clips (ANI-77).

## Steps (part 2)

Use a **new** Parkour project (step 1 above) and press **Play**. Press **H** to hide the instructions if they cover the
runner.

5. **Slide (purple bar after the pool).** Hold **Left Shift** and **W** to run at the bar, and press **Left Ctrl** about
   3 m before it. Check: the runner drops into a low knee slide with one hand on the floor, passes under the bar, and
   gets up running. The camera ducks under the bar with him (GPL-116).
6. **Crawl (low purple tunnel).** Hold **Left Ctrl** and **W** into the tunnel. Check: at the entrance the runner goes
   down onto hands and knees and crawls, low to the floor. The camera follows him under the roof (GPL-116).
7. **Balance (brown beam over the first pit).** Release **Left Ctrl** and walk (**W** without Shift) onto the beam.
   Check: he walks carefully with his arms out, and walks normally again past the beam.
8. **Side wall run, wall on the right (red wall at the last pit).** From about 8 m before the pit, keep half a metre
   left of the wall's line, run (**Shift** + **W**) and press **Space** at the pit's edge. Check: his feet go to the
   wall on his right and his body leans away from it (left) while he runs along it; no jump in height when he lands on
   the wall.
9. **Side wall run, wall on the left.** The course has no wall on the left. To see it, select the **Side wall** object
   in Edit mode, negate its **Position X** (1.45 to -1.45), press Play and repeat step 8 on the other side. Check: his
   feet go to the wall on his left and he leans right. Undo the change after.
10. **Monkey bars (steel bars over the second pit).** Walk toward the bars and press **Space** under their near end.
    Check: he catches the bars with both hands overhead, hands on the bar, and hangs with his legs swinging gently
    back and forth (no jump in the loop). Hold **W**: he moves along the bars, still hanging and swinging. **Left Ctrl**
    lets go. The camera sits close behind him under the bars.

## Pole climb and pole slide

Done in [ANI-77](ANI-77.md), with IK instead of clips. The rest of this section is out of date.

Pole climb and pole slide are still in `TraversalComponent.UNCLIPPED` (they keep the current clip) until the human
finds clips: ANI-77. The swing bar plays the template's `rope_swing` clip, which is not In Place. Mixamo download
settings: **FBX Binary, Without Skin, 30 fps, In Place checked** (when offered), default character, into
`~/mixamo/parkour/`; then skate-animation adds the specs and runs `tools/scripts/mixamo_parkour.sh`.

## Run by the agent (2026-12-21)

- Headless: `CrouchClipsTest` (built from the source, loop, in place, the lower foot on the floor and hips at least
  0.2 m down at four times through each clip, the locomotion keys find these clips), `ParkourTemplateTest` (the
  runner's crouch requests find the crouch clips, idle still finds `idle_0`), `PostureTest`.
- Run lane, a new Parkour project, input `docs/testing/ANI-74-crouch.jsonl` (crouch from frame 30, forward from frame
  300; job `20261221-172125-animation-33c3`): at 18 s the runner stands crouched in place, at 30 s he walks crouched
  with his feet on the floor.

## Run by the agent (2026-12-21, part 2)

- Headless: `MixamoParkourClipsTest` (the five clips ship, play in place, the wall runs keep one hips height, each
  traversal state finds its own clip), `ParkourTemplateTest` (the runner's slide, crawl, balance and both side wall
  run requests find their clips), `TraversalClimbTest` (UNCLIPPED states have no clip, the others do), `PostureTest`.
- Run lane, a new Parkour project with the runner placed before each station (`build/ani74b/`, git-ignored), input
  timelines `docs/testing/ANI-74-{slide,crawl,balance,side-wall}.jsonl`, frames read from each job's `video.avi`:
  - slide (job `20261221-191431-animation-3c4a`): low knee slide with a hand down under the bar, then up and running.
  - crawl (`20261221-191859-animation-da69`, tunnel roof hidden in that copy): down on hands and knees at the
    entrance; the follow camera loses him inside the tunnel.
  - balance (`20261221-192102-animation-f161`): arms out on the beam, a normal walk past it.
  - side wall run right (`20261221-190343-animation-48e6`): feet on the wall at his right, leaning left.
  - side wall run left (`20261221-190854-animation-5e04`, the wall moved to x -1.45): feet on the wall at his left,
    leaning right.
- Not run: a gamepad.
- Monkey bars (part 3; job `20261221-203519-animation-9d56`, a new Parkour project with the runner at z -189.5, input
  `docs/testing/ANI-74-bars.jsonl`): caught the bars, both hands gripping overhead, legs swinging in the loop, moved
  along with W. Headless: `MixamoParkourClipsTest` (the bars clip is 1.7 s, loops on the same first and last pose,
  in place, holds both hands; the ping-pong mirrors keys in time), `ParkourTemplateTest` (BARS finds the clip on the
  runner), the traversal tests.
