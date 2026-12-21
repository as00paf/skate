# ANI-69: the Mixamo jump plays in place

## What was checked

- `assets/Animations/jump.fbx` (the `jump` clip of every template's character: Parkour, FPS arena, Big Island, Feature
  Showcase, and the humanoid and skater controllers) is already Mixamo's **In Place** export: its hips sway at most
  0.13 m and end where they start. A clip without In Place ends about a metre ahead. No new download is needed.
- The FBX import keeps the hips' movement out of the pose (it stays aside as root offsets), so on James the hips of
  every engine clip (`EngineDefaults.Animations.ALL`) stay over the character's origin from start to end.
- `AnimationLoaderInPlaceTest` keeps both true.

## Steps

1. Create a project from the **Parkour** template and press **Play**.
2. Without moving, press **Space**. Expected: the runner jumps straight up and lands on the spot he left. His feet,
   his shadow and the capsule stay together, and he does not slide forward or back during the jump.
3. Hold **W**, then press **Space** while running. Expected: the body moves only as fast as the run; the jump clip adds
   no forward slide of its own.
4. Optional, the run lane:
   `tools/herdr/build.sh run editor --project <parkour project> --play --input docs/testing/GPL-99-jump.jsonl --video --seconds 12`.
   Expected: in the video the runner leaves the ground and comes down on the same spot (about 1 s after Play starts).

## Run by the agent (2026-12-21)

- `AnimationLoaderInPlaceTest` (headless, the real `james.glb` and clips).
- Run lane, a new Parkour project: job `20261221-114450-animation-334a` (video frames 30 to 52): the runner jumps
  straight up and lands where he took off, the body never leaves the capsule.

Step 3 by hand was not run by the agent.
