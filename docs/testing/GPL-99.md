# GPL-99: Parkour camera no longer jams against the runner's back; the jump leaves the ground

**Camera (fixed).** The follow camera's spring arm sweeps a sphere from the pivot (inside the runner) back to the
camera and should ignore the runner's own body. The engine passed only the target's `RigidBody3D` to that sweep. The
Parkour runner has a `CharacterBody3D` (a capsule), so nothing was excluded: the sweep hit the runner's own capsule at
once, and the arm dropped to `minDistance` (0.6 m), against the runner's back. `FollowCameraSystem` now excludes the
target's body of any kind (`CharacterBodies.of`: a rigid body or a character capsule).

**Jump (works; the timeline was the problem).** The jump action lifts the runner about 0.6 m. With
`docs/testing/EDT-206-jump.jsonl` in the real editor, the runner never jumped. The reason: the timeline's clock
advances by the frame's wall-clock `dt`, and the first Play frame carries the project-load hitch (about 5 s). The press
at 1.0 s and the release at 1.2 s were both applied in that first step, so the jump was never seen as held. This is
in the input timeline (INP/EDT), not gameplay, and is reported to the lead. `docs/testing/GPL-99-jump.jsonl` presses
jump by frame (60 to 75), which the hitch cannot squash.

## Steps

1. Create a project from the **Parkour** template (or open an existing one) and press **Play**.
   Expected: the camera sits about 4.5 m behind and a little above the runner, the whole runner in view, and stays
   there. It does not slide up against the runner's back after about a second.
2. Press **Space**. Expected: the runner jumps (its shadow separates from its feet) and the camera keeps it framed.
3. Walk backwards (S) until the runner's back is near the start of the course, then turn the camera (mouse) so it
   looks along a wall or the vault box. Expected: the camera still pulls in front of walls (the spring arm works); it
   only ignores the runner itself.
4. Optional, the run lane:
   `tools/herdr/build.sh run editor --project <parkour project> --play --input docs/testing/GPL-99-jump.jsonl --video --seconds 10`.
   Expected: the video shows the runner in the air about one second into Play, framed from behind. Play starts 3.5
   to 6 s after the window opens, so pick `--shot` times from the video. With `EDT-206-jump.jsonl` the runner does not
   jump until the timeline issue above is fixed.

## Run by the agent (2026-12-17)

- `ParkourPlayTest` (headless, a new project from the Parkour template, `scene.run` at 60 Hz with the engine's
  systems): both timelines lift the runner more than 0.3 m above the no-input run; the camera stays more than 3.5 m
  from the runner's pivot and behind it, with and without the jump. Without the fix the camera test fails at 0.6 m.
- `FollowCameraSystemTest`: the probe gets the target's `RigidBody3D`, or its `CharacterBody3D` when it has one.
- Real editor (run lane, a Parkour project made from the current template): job `20261217-155220-gameplay-8484`,
  `shot-6.7s.png`: the runner is in the air, framed from behind at the follow distance. Video of the same jump: job
  `20261217-154606-gameplay-53e9`. With `EDT-206-jump.jsonl`, job `20261217-145022-gameplay-4c81` shows the camera framed
  as it should be but the runner never in the air (the timeline issue above).

Steps 1-3 by hand (keyboard and mouse in the editor) were not run by the agent; step 4 was.
