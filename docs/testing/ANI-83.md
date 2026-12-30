# ANI-83: the runner faces the ladder he climbs

## What changed

- The Mixamo ladder clip is authored facing backward. The runner climbed with his back to the ladder, and his arms and
  legs crossed to reach the hand and foot targets, which were on the right sides. The clip is now turned half a turn
  when it is built (`MixamoParkourClips.Spec.turnAround`), and `parkour_ladder.skanim` is rebuilt.
- The climbing wall and the pole do not have this fault: the runner faces both. The pole still has no clip of its own
  (ANI-77).

## Steps

1. Create a new project from the **Parkour** template, or open an existing one that uses the engine's clips, and press
   **Play**.
2. Go to the yellow ladder, after the brown climbing wall, and walk into it with **W**. Release **W** halfway up.
   - Expected: you see the runner's back. His left hand and left foot are on the left of the ladder, his right hand and
     right foot on the right, and nothing is crossed.
3. Hold **W** to the top, then come back and climb down with **S**.
   - Expected: he faces the ladder all the way, and climbs onto the platform at the top.

## Known, not part of this task

While he holds still, his body keeps moving up and down: the clip goes on playing, and its rise is added to the body's.
It shows most on the brown climbing wall. It was there before.

## Automated

`ParkourClimbPoseTest`, the real scene with its clips, physics and IK, no window: hips, chest and head face the ladder,
the climbing wall and the pole; hands and feet are on their own sides; on the ladder they are within 15 cm of it.

## Run by the agent (2026-12-29)

- Editor window, Play, the runner placed before the ladder, W for 0.9 s, then held (job
  `20261229-190931-animation-3af8`, `shot-15s.png`): his back is to the camera, his hands and feet are on the ladder on
  their own sides.
- Not seen in a window: climbing down, the climbing wall and the pole (the last two are covered by the test).
