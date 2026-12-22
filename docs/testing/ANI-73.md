# ANI-73: FBX clips keep their hips height

## What changed

- The animation loader threw away the hips translation of every FBX (and other Assimp) clip, so every clip played
  with the hips at the character's standing height: a run did not lower the body, a jump did not lift it, a roll left
  the hips a metre above the floor.
- The hips now keep their **height** from the clip, measured against the clip file's own rest pose and converted to
  metres (Mixamo files are in centimetres). Their **sideways** movement still stays out of the pose (it is kept as root
  offsets for root motion), so clips still play in place (ANI-69).
- Root motion counts the vertical movement once (the root offsets), not twice.
- Committed clips built from the loader were rebuilt: `ShowcaseIkWeights.skanim` now bobs with its walk; the Combat
  and Quaternius Parkour clips change only by float noise (their hips come from the root offsets).

## Steps

1. Create a project from the **Parkour** template (or reuse one) and press **Play**.
2. Stand still. Check: the runner's feet are on the floor (not floating, not sunk), shadow under the feet.
3. Press **Space**. Check: the body crouches before take-off, rises clearly during the jump and lands on the spot he
   left; no forward or sideways slide.
4. Hold **W** with **Left Shift** (run). Check: the body is a little lower than when standing and bobs with each
   stride; the feet do not slide sideways out of the capsule.
5. Open the **Feature Showcase** template and play: the IK-curve walker's hips bob with its steps; the skater in the
   Skate template still rides crouched (GPL-106).

## Run by the agent (2026-12-21)

- Headless: `AnimationLoaderHipsHeightTest` (jump apex +0.27 m, running lower and bobbing, no sideways hips, root
  motion climb counted once), `AnimationLoaderInPlaceTest` (ANI-69), `RootMotionBakeGroundedHipsTest`,
  `MainSceneSkatePushAndTrickTest`, `MainSceneFootIkPoseTest`, `ParkourPlayTest`, `ParkourTemplateTest`,
  `ParkourClipsTest`, `MixamoParkourClipsTest`, `CombatClipsTest`, `ShowcaseClipsGoldenTest`.
- Run lane, Parkour project with the jump input (job `20261221-162149-animation-e14c`, video frames 32 to 47): the
  runner stands on the floor, jumps straight up and lands where he took off.

Steps 4 and 5 by hand were not run by the agent.
