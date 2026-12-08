# PHY-17: Jolt physics backend

Projects can run on **Jolt** as well as Bullet (the default) and Simple. The backend is chosen per project: in the
New Project wizard, in Project Settings › Physics backend, in the Export wizard, or with `skate create --physics jolt`.
Exported games use their project's backend. If Jolt's native library cannot load, the game uses Bullet and logs why.

Slices a–e (the backend, contacts and triggers, joints, ragdolls and vehicles, debug draw, stats, benchmark) and slice
f (choosing it per project, EDT-59 and EDT-115) are in master. This last part checks the whole Feature Showcase on Jolt.
It also fixes a Jolt bug the check found: a nearly flat capsule collider (a ball made of a capsule with almost no
height, like the showcase's balls) lost contact with the ground while it tumbled and sank into the floor. Jolt now
builds such a capsule as a sphere.

## Steps

Human testing is skipped for now; the headless tests below are the acceptance. To check by hand later:

1. Create a project from the Feature Showcase template with Physics backend **Jolt** (or open the showcase and set
   Project Settings › Physics backend to Jolt). Expected: no fallback warning in the console.
2. Press Play and fly to the Physics area. Expected: the box stack, the solver tower and the balls fall and settle.
   The two blue balls roll down their banks and across the floor without sinking into it.
3. Visit Joints, Vehicle, Destruction and Nature. Expected: the pendulum and lamp swing, the slider block drops to its
   limit, the car rests on its suspension, the crates and the barrel break, and props float in the pool.
4. Set the backend back to Bullet. Expected: the open scene reloads and plays as before.

## Covered headlessly

- `FeatureShowcaseJoltSmokeTest`: the whole `FeatureShowcaseSmokeTest` (37 checks: physics, ragdoll, pool,
  joints, vehicle, destruction, walker, terrain, city, surfaces, UI, audio and more), with the project created on
  Jolt. Its first check, `Showcase_Backend_PlaysOnTheProjectsBackendWithoutFallingBack`, asserts that opening the
  project applies Jolt, that the world is a `JoltPhysics3D`, and that the factory reported no fallback.
- `FeatureShowcaseSmokeTest` runs the same checks on Bullet.
- `JoltPhysics3DTest.JoltShapes_NearFlatCapsule_TumblesOnTheGroundWithoutSinking` (Bullet and Jolt): a near-flat
  capsule spinning in place and a scaled one rolling across the ground keep their radius above it.
- Physics test classes run on Bullet and Jolt through `PhysicsBackends.core()`, `contacts()` and `joints()`.
