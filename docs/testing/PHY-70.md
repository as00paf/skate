# PHY-70: physics CPU per frame in the Android Showcase

REN-110 measured PhysicsSystem at 5.2 ms and GroundProbeSystem at 1.0 ms per frame in the Showcase on the Pixel 8
Pro. This change cuts the native calls and allocations physics makes on every step. The simulation and query
results do not change.

## What changed

- **Closest ray** (`BulletPhysics3D.raycast`). It scans the raw hit list for the closest valid hit. Before, it built,
  sorted and mapped every hit through `raycastAll` and then kept only the first. The ground probe casts up to seven
  rays per character on every step.
- **All hits** (`raycastAll`). It uses libbulletjme's raw ray test with a reused list, and sorts once after
  filtering. Before, libbulletjme sorted into a new list, and the code sorted again.
- **Shape casts** (`shapeCast`). The probe shape is cached by value, and the transforms and result list are reused.
  Before, every cast built a new native convex shape. Cached keys copy the caller's vectors, so mutating a `Box`
  afterwards cannot alias an entry.
- **Buoyancy** (`BuoyancySystem`). The per-sample forces are summed into one force and one torque
  (`IRigidBodyHandle.applyForceAndTorque`), so a floating body costs 2 native calls instead of one per sample (8+).
  On Bullet this is exactly the split `applyForce` makes internally. The collider count check no longer builds a list
  for every body on every step.
- **Static bodies** (`PhysicsSystem`). The step no longer reads static bodies back: their pose only changes through
  a teleport, and a teleport restarts their interpolation state. The freeze check skips static bodies before its
  native calls.

## Device A/B (same session)

Pixel 8 Pro, debuggable test APK, mobile tier, Showcase. Scratch probe `PhysicsCostProbeTest` (deleted after the
run) with temporary section timers in `PhysicsSystem.fixedUpdate` and `GroundProbeSystem`. A runtime switch toggled
the old and new code paths. Schedule: 40 s warm-up, then 8 rounds in the order old, new, new, old, old, new, new, old.
Each round waited 1.5 s after the switch and recorded 4 s. Thermal status was 0 in every round. Job
`20261216-190712-physics-2523`.

| Round | Code | fps | PhysicsSystem ms/frame | GroundProbeSystem ms/frame | body read-back | water | character afterStep |
|---|---|---|---|---|---|---|---|
| 0 | old | 24.5 | 5.95 | 1.16 | 0.42 | 1.56 | 1.24 |
| 1 | new | 21.8 | 5.70 | 0.94 | 0.23 | 1.48 | 1.13 |
| 2 | new | 23.8 | 5.44 | 0.87 | 0.22 | 1.29 | 1.10 |
| 3 | old | 25.0 | 5.62 | 1.10 | 0.41 | 1.44 | 1.18 |
| 4 | old | 25.8 | 5.44 | 1.01 | 0.40 | 1.39 | 1.16 |
| 5 | new | 25.5 | 4.96 | 0.79 | 0.23 | 1.23 | 1.05 |
| 6 | new | 25.8 | 4.82 | 0.88 | 0.20 | 1.17 | 1.02 |
| 7 | old | 18.5 | 6.69 | 1.64 | 0.61 | 1.65 | 1.38 |
| **mean old** | | **23.4** | **5.92** | **1.23** | 0.46 | 1.51 | 1.24 |
| **mean new** | | **24.2** | **5.23** | **0.87** | 0.22 | 1.29 | 1.07 |

PhysicsSystem drops 0.69 ms per frame (-12%), and GroundProbeSystem drops 0.36 ms (-29%). Every old/new pair
favours the new code. The fps and update times are noisy: other agents' jobs shared the build host that
session.

## What is left (per frame, new code)

- Water 1.3 ms. About a third is `WaterQueries.refreshOcean`: `OceanRuntime.find` and `findTerrain` walk the scene
  tree on every fixed step. That code belongs to the environment owner and is not changed here.
- Bullet's own step 0.9 ms and the per-body `contactTest` for collision events 0.47 ms.
- Character ground sweeps 1.05 ms: about 12 sweeps per step at about 45 µs each, almost all of it inside
  `sweepTestNative`. Each sweep returns about 0.8 hits, so the cost is the native sweep plus the debuggable app's
  CheckJNI. A release export pays less on every native call.
- The raycast vehicle 0.7 ms.

## Tests

- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.physics3d.*" --tests "com.pafoid.skate.engine.ecs.systems.Physics*" --tests "com.pafoid.skate.engine.ecs.systems.Buoyancy*" --tests "com.pafoid.skate.architecture.*" --tests "com.pafoid.skate.templates.showcase.*"`
- New: `ClosestQueriesTest` covers the closest ray against the filters and `raycastAll`, repeated and distinct probe
  shapes, a mutated `Box` key, and cache overflow. `ForceAndTorqueTest` checks that on Bullet the summed force and
  torque move a body as the separate forces do, and that the default couple implementation applies the same total.
  `PhysicsTransformSyncTest.running_AStaticBodyTeleportedInPlay_...` checks that a teleported static body keeps its
  new pose and that dynamic bodies are still read back.

## By hand (editor)

1. Open the Feature Showcase (`templates/showcase`) and press Play.
2. Walk the player onto the pool and swim area. Expected: boxes, balls and logs float, right themselves and bob as
   before. A tilted box rotates back to flat.
3. Walk up and down the stairs and slopes. Expected: the walkers keep their footing and step up as before. The ground
   probe and the capsule sweep give the same results.
4. Drive the toy car. Expected: it rides on its wheels as before (the wheel rays use `raycastAll`).
