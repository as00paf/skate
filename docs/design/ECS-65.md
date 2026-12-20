# ECS-65: systems that only see top-level objects

Status: design and triage. Code changes are the follow-up tasks at the end (the lead files them).

## Why they are top-level-only

`ComponentQuery(topLevelOnly = true)` visits `scene.children` only. Every system below chose it for one of three reasons:

1. **Local is world.** A top-level object's local TRS is its world transform, and `worldMatrix` is rebuilt late in the
   frame (`AnimationSystem`, `PhysicsSystem` ragdolls, `MountCarry` say so). Writing a body or a bone pose back as
   local TRS is only correct at the root. Under a moved or rotated parent it is wrong.
2. **No double ownership.** An imported model has nested `Animator` / `SkeletonComponent` / `RigidBody3D` children
   (sub-meshes, sockets). Walking all descendants would animate or simulate them a second time.
3. **Name lookup is a root scan.** `findMountObject` and the `AudioSystem` scans use `scene.children` and match by
   name or component, with no index.

Consequence: any object with these components placed inside a group (an area folder, a prefab wrapper) is silently
ignored. The Feature Showcase works around it with `ROOT_ONLY_COMPONENTS` (~30 top-level rows).

## Shared query change (ECS, one change for all owners)

- `ComponentQuery` gets `nesting: Nesting` replacing `topLevelOnly: Boolean`:
  - `ALL` (default today), `TOP_LEVEL` (kept, same as today), `OUTERMOST` (a match hides the matches under it: the
    nearest owner wins, which fixes reason 2 without losing nested rigs).
  - `OUTERMOST` is the new default for the systems below. `topLevelOnly = true` stays as a deprecated alias of
    `TOP_LEVEL` until the follow-ups land.
- `GameObject` exposes world-space accessors that do not depend on the late `worldMatrix` rebuild:
  `worldPosition`, `worldRotation`, `setWorldPose(pos, rot)` (computes the local TRS from the parent's world pose
  when the object is nested; identical to a plain set at the root). Reason 1 is solved by systems using these
  instead of reading or writing local TRS.
- `Scene.findByName(name)` / `findMountObject` backed by a name index invalidated by `EcsChanges` (the same version
  counter queries use). It matches at any depth, first in pre-order, excluding `self`. Duplicate names at different
  depths resolve to the shallowest.
- Dynamic bodies and ragdolls under a parent keep simulating in world space; a nested `RigidBody3D` writes back
  through `setWorldPose` and its parent's transform is not propagated to it after creation (documented limitation,
  as for any physics-driven child).

## Systems, owner and change

| System (file) | Query today | Owner | Change |
|---|---|---|---|
| AnimationSystem | Animator + Skeleton | ANI | `OUTERMOST`; read the root translation via `worldPosition` |
| CharacterAnimationSystem | CharacterAnimationComponent | ANI | `OUTERMOST` |
| FootIkSystem | FootIk + Animator + Skeleton | ANI | `OUTERMOST`; mount via `findMountObject` index |
| IkSetupSystem | IkSetup + Animator + Skeleton | ANI | `OUTERMOST` |
| SkateLandingLook | Skate state + IkSetup + body | ANI | `OUTERMOST`, world pose |
| InputSampleSystem | InputStateComponent | ECS | `OUTERMOST` (one writer per owner; trivial) |
| CharacterMotionSystem | MotionIntent + GroundState + body | GPL | `OUTERMOST`; velocity/pose through world accessors |
| LocomotionSystem | locomotion set + body | GPL | `OUTERMOST` |
| TraversalSystem | traversal set + body | GPL | `OUTERMOST` |
| SwimSystem | swim set + body | GPL | `OUTERMOST` |
| RespawnSystem | PlayerController + body | GPL | `OUTERMOST`; respawn point set in world space |
| SkateSystems (2 queries), SkateSurfaceSystem, SkateBailCraterSystem | SKATER set | GPL | `OUTERMOST` |
| SkateSurfaceAudio, SkateSurfaceParticles | Skate state + body | GPL | `OUTERMOST`; anchors via `worldPosition` |
| TrailStampSystem | TrailWriter + Transform | GPL | `OUTERMOST`; stamp in world space |
| MountSystem, MountFollowSystem, MountCarry | MountRider + body/Transform | GPL | `OUTERMOST`; `findMountObject` becomes the indexed lookup (also used by `GameplayFacades`) |
| RagdollSystem | Skeleton + Ragdoll + Transform | PHY | `OUTERMOST`; world pose for bone bodies |
| PhysicsSystem: ragdolls, vehicles | Ragdoll; Vehicle + body | PHY | `OUTERMOST`; the `bodies` and `characters` queries are already `ALL` |
| AudioSystem (scans at the root: emitters, reverb zones, water ambience, listener) | `scene.children` | AUD | use a cached `ComponentQuery` with `ALL` nesting and world positions; listener = first enabled in pre-order |

`ECS` owns the shared change and `InputSampleSystem`; each other owner migrates its systems once the shared API
exists and adds a test that the system acts on the same object nested one group deep and moved.

## Follow-up tasks (to be filed by the lead)

1. **ECS**: `Nesting` on `ComponentQuery` / `System.query`, `GameObject` world accessors, `Scene.findByName` index,
   `findMountObject` on it; `InputSampleSystem`; tests in `ComponentQueryTest`.
2. **ANI**: AnimationSystem, CharacterAnimationSystem, FootIkSystem, IkSetupSystem, SkateLandingLook.
3. **GPL**: CharacterMotion, Locomotion, Traversal, Swim, Respawn, Skate systems, SkateSurface*, TrailStamp, Mount*.
4. **PHY**: RagdollSystem, PhysicsSystem ragdoll and vehicle queries, nested body write-back rule.
5. **AUD**: AudioSystem scans and listener.
6. **SMP** (after 1-5): drop `ROOT_ONLY_COMPONENTS` and the `FeatureShowcase` mount-target special case so all
   ~30 rows move into their area groups.
