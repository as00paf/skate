# ANI-64: AnimationSystem CPU per frame on mobile

REN-110 measured AnimationSystem at 3.6 ms per frame in the Feature Showcase on the Pixel 8 Pro (`Animation.update`
and `SkeletonMath.computeGlobalTransforms`). This change makes clip evaluation cheaper. The pose is the same bit for
bit, so nothing on screen changes.

## What changed

- `Animation.update` allocated four objects per bone per frame (position, rotation, scale, matrix) and read the full
  TRS back from each bone's matrix. It now reuses scratch per call and reads back only the components that no channel
  of the clip writes. A component with a channel is overwritten anyway; one without keeps the bone's current value, as
  before. It also looks up the skeleton's bone cache once per clip instead of once per bone.
- LINEAR rotation sampling (`AnimationSampler.sampleQuaternionf`) takes a scratch quaternion instead of allocating two.
- `Pose.setBones` copies a skeleton into a pose without allocating (used by `ClipMotion`, `RestMotion` and
  `Animator.evaluateBasePose`). Before, each of these built a filtered bone list and decomposed with three new
  objects per bone.
- Blend trees (1D and 2D) keep their second pose between evaluations. A layer without a mask no longer builds a
  whole-body mask every frame.
- In `AnimationSystem`'s clip path (no controller), the global transforms were computed twice per frame. They are
  now computed once, inside `buildSkinMatrices`.

## Same-session A/B on the Pixel 8 Pro

Job `20261216-180457-animation-b73b`, scratch probe `AniAbProbeTest` with a scratch switch back to the old code, both
since deleted. After 40 s of warm-up came 48 rounds in the order old, new, new, old (repeated). Each round waited
0.5 s after the switch, then recorded 2 s. AnimationSystem was timed around its own `update`. Only rounds with thermal
status 0 and power save off count: the first 14 rounds, 7 per variant. After them the shared phone warmed to thermal
status 1.

| Variant | Frames | Skeletons updated per frame | AnimationSystem ms per frame | µs per skeleton update |
|---|---|---|---|---|
| old | 290 | 12.1 | **4.56** | 376 |
| new | 311 | 11.2 | **2.40** | 215 |

The number of skeletons updated per frame moves with the game (LOD: off-screen characters update at 4 Hz), so the
per-skeleton cost is the fairer comparison: −43%. The rounds at thermal status 1 (not counted) agree pair by pair:
new 195–305 µs per skeleton, old 335–520 µs. The test APK is debuggable, so the absolute times are upper bounds
for a release export.

Note: the screenshot at the end of the job showed another app in front. Someone used the phone after the probe, and
rounds 38–41 recorded one frame each. The counted rounds have normal frame counts (about 20 fps), so the player was in
front for them.

Not done here: `FootIkSystem` (1.0 ms) is mostly ground raycasts. `IkSetupSystem` looks up IK targets by name and
walks the whole scene each frame for a name the character does not hold. Caching those lookups is a follow-up.

## Tests

- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.animation.ClipEvaluationCostTest"`:
  - clip sampling matches the straightforward evaluation exactly over 40 frames (bind pose, partial channels, a
    sampler without keys);
  - components a clip does not animate are kept;
  - a replaced bone is found again;
  - the sampler gives the same result with and without scratch;
  - `setBones` matches `setBone` per bone;
  - blend trees reuse their pose and still blend.
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.animation.*" --tests "com.pafoid.skate.engine.ecs.*" --tests "com.pafoid.skate.engine.utils.*"`

## By hand (editor)

1. Open the Feature Showcase and press Play.
2. Watch the player and the NPC characters walk, run and idle. Expected: they animate exactly as before. Walk/run
   blends are smooth, crossfades between states do not pop, and the feet still plant (foot IK).
3. Select a character, open the Animator inspector, play a single clip with Play, then Stop. Expected: the clip
   plays and the pose resets, as before.
