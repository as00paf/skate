# INP-35: the input timeline advances by simulated time: how to test

`InputSystem` now steps a playing input timeline by the frame's simulated time: the real `dt` capped to
`InputSystem.maxTimelineStep` (default 5 x 1/60 s, SystemManager's `maxFixedSteps` x `fixedTimeStep`). Before, the
first editor Play frame after a project load (several seconds of real time) made both events of
[`EDT-206-jump.jsonl`](EDT-206-jump.jsonl) (press at 1.0 s, release at 1.2 s) due on the same frame, so the player
never jumped.

## Automated (run by the agent)

- `InputSystemTimelineTest.InputSystem_LongFirstFrameKeepsPressAndReleaseOnSeparateFrames`: a 5.3 s first frame, then
  1/60 s frames: jump is pressed once and held for 12 frames (0.2 s).
- `InputSystemTimelineTest.InputSystem_SimulatedStepCapsLongFrames`: the pure cap function.

## Run lane (run by the agent)

1. Make a Parkour project: `skate sample parkour --dir <folder>` (or New Project, Parkour template).
2. `tools/herdr/build.sh run editor --project <folder>/Parkour --play --input docs/testing/EDT-206-jump.jsonl --seconds 15 --video`
3. The result prints `input timeline: playing (2 events)`. In `video.avi`, about 1 s after the scene first shows
   (2.9 to 3.2 s into the video on the agent's run), the runner jumps straight up out of the follow camera's view
   and lands again. Shots at fixed seconds can miss it: the jump is in the first seconds of Play.

## Manual

1. Start the editor with `--project <Parkour project> --play --input <repository>\docs\testing\EDT-206-jump.jsonl`.
2. About one second after Play starts, the runner jumps once, without any key pressed.
