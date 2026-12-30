# ANI-84: a character starts in its first pose

## What changed

- The first frame after the splash showed the T-pose: the level of detail skipped a character that had never been posed
  when it counted as off screen. The first update is never skipped now, and it goes to the first state without
  a blend.
- After Restart, one frame was drawn before the scene ran, and more while a terrain loaded. They show the start of the
  character's first clip now. So does a character spawned after the animation of its frame.
- The 0.4 s blend with the arms out was the falling clip: the skater is placed 15 cm above the ground, and the drop
  counted as a fall. A character placed less than its snap distance (0.3 m) above the ground drops in its first pose.
- Foot IK, `IkSetup` chains and a carried board are in place in the first frame instead of fading in.

## Steps

1. Create a project from the **Skate** template, export it (**Windows**, default splash) and start the game.
   - Expected: when the splash has faded to black, the skater stands idle, arms down. His arms do not go out to the
     sides, then or in the next second.
2. Press **Esc**, then **Restart**. Do it a few times.
   - Expected: he stands idle in the first frame each time.
3. In the editor, press **Play** on the same scene.
   - Expected: he goes from the T-pose of the edit view to idle at once, without raising his arms.
4. Jump with **Space** off the board, and walk off a ledge.
   - Expected: the falling pose still plays.

## Automated

- `FirstPoseTest`: scene start, Restart (the frame before the scene runs, and frames held for loading), spawned later,
  and a character without a controller; the camera looks away in all of them.
- `MainSceneFirstPoseTest`: the real skater, clips and physics, on foot and on the board: one state for 40 frames, no
  jump of the hand.
- `FootIkSystemTest`, `LocomotionSystemTest`: feet on uneven ground in the first frame; dropping onto the ground is not
  a fall, falling from higher up is.

## Run by the agent (2026-12-29)

- Exported Skate game with `run game --video`. Before (job `20261229-193856-animation-590f`): T-pose in the first frame
  after the splash, arms out 2 frames later. After (job `20261229-195420-animation-c9b1`): idle in every frame.
- Not seen in a window: Restart, Play in the editor, and a character spawned later (covered by the tests).
