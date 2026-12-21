# ECS-69: Transform rotation stored as a quaternion

Status: design, awaiting approval. No code yet. The lead files the slices at the end.

Decision (human, 2026-12-21, engine-norms audit `docs/audit/engine-norms.md` §9.1 on agents/qa 55071c2f9):
`Transform` stores a quaternion. The inspector shows and edits Euler degrees. Scene files may keep degrees (ECS-09,
`docs/design/conventions.md`).

## The problem today

`Transform.rotation` is a public, mutable `Vector3f` of Euler XYZ degrees (R = Rx·Ry·Rz). It is both the stored
state and the only API. Every pose that is a quaternion goes quaternion → `getEulerAnglesXYZ` → degrees → back to a
quaternion or matrix, and this happens every frame for physics bodies and characters. Near ±90° pitch the outer angles
are undefined. JOML's `asin` loses precision there and the X and Z angles jump by 180°. `MotionMath.eulerXYZ` exists
only to work around this. Each consumer also rebuilds the matrix itself (`rotate(x)·rotate(y)·rotate(z)` or
`rotationXYZ`), in about 20 copies.

## New Transform API

```kotlin
@Serializable
data class Transform(
    @Contextual val translation: Vector3f = Vector3f(),
    @Contextual val scale: Vector3f = Vector3f(1f, 1f, 1f),
    /** Local Euler XYZ degrees, as shown in the inspector and saved in scenes. Writing it in place still works (see Sync). */
    @Contextual val rotation: Vector3f = Vector3f(),
) : Component() {
    /** Local rotation. This is what the matrix, physics, animation and networking use. Read-only view. */
    val orientation: Quaternionfc            // syncs from `rotation` first if `rotation` was edited in place

    fun setOrientation(q: Quaternionfc): Transform    // normalizes, then derives `rotation` (closest Euler, below)
    fun rotate(q: Quaternionfc): Transform            // orientation = orientation · q (local axes)
    fun rotateWorld(q: Quaternionfc): Transform       // orientation = q · orientation (parent axes)
    fun setEulerDegrees(x: Float, y: Float, z: Float): Transform   // same as rotation.set(...), explicit
    fun lookAt(target: Vector3f, up: Vector3f = WORLD_UP)          // via Quaternionf.lookAlong, no asin/atan2
}
```

- **Storage.** A `@Transient private val q = Quaternionf()` holds the rotation. `orientation` returns it as
  `Quaternionfc` (JOML's read-only interface), so nobody can change it without going through a setter.
- **`rotation` stays.** It becomes the *Euler hint*: the Euler view of `q` that the user sees, types and saves.
  Unity has the same thing (`m_LocalEulerAnglesHint`). Keeping the name and the live `Vector3f` means that ~60
  authoring call sites (templates, editor commands, camera rigs, scripts: `rotation.y = 90f`) keep compiling and
  working, and the migration can go one domain at a time (slices below).
- **Sync.** Transform keeps a `@Transient syncedEuler` snapshot, the value of `rotation` when `q` was last
  derived from it or written to it.
  - Reading `orientation`: if `rotation != syncedEuler` (someone wrote the Euler in place), rebuild
    `q = rotationXYZ(rad(rotation))` and set `syncedEuler = rotation`. Otherwise return `q` unchanged. The check is
    three float compares.
  - `setOrientation(q')`: store `q'` normalized, then compute `rotation = closestEuler(q', rotation)` and set
    `syncedEuler = rotation`. The hint follows eagerly, because a live `Vector3f` read cannot be intercepted.
  - Last write wins in both orders. A quaternion written by physics is never rebuilt from its own Euler (the snapshot
    matches), so the per-frame loss goes away.
  - `TransformSystem` reads `orientation` once per object per frame, on the game thread, before it builds
    matrices. Any read after an in-place Euler write therefore sees it in the same frame. The lazy write on read is
    the same threading contract as today's `localMatrix`: Transforms belong to the scene's thread (see the
    worker-thread note in 0f1b12552).
- **Matrix.** `TransformSystem.updateLocalMatrix`, `GameObject.worldMatrix()`, `worldRotation` and `setWorldPose`
  use `translationRotateScale(translation, orientation, scale)`. `setWorldPose` loses its hand-written
  `atan2/asin` and calls `setOrientation(parentInv · rotation)`.
- **`copyFrom`, `reset`, `equals`, `hashCode`.** `copyFrom` and `reset` copy `q`, `rotation` and `syncedEuler`
  together, so a copy is exact and is not rebuilt from Euler. `equals` and `hashCode` stay on the serialized state
  (translation, scale, `rotation`), so undo, `EditorAutomationOps` and prefab diffs behave as today.
- **Helpers** (ECS, `engine/utils/EulerMath.kt`, replacing `GizmoMath.quaternionOf/eulerDegrees`,
  `MotionMath.eulerXYZ` and the ~20 inline `rotationXYZ(toRadians…)` copies):
  `quatFromEulerDegrees(v, out)`, `eulerDegrees(q, out)` (stable `atan2` form, from `MotionMath.eulerXYZ`) and
  `closestEulerDegrees(q, hint, out)`.

## Inspector: Euler editing without gimbal drift

`closestEulerDegrees(q, hint)`:
1. Decompose `q` into the two XYZ solutions: `(x, y, z)` and `(x+180, 180−y, z+180)`.
2. Shift each angle of each solution by a multiple of 360 so it lies within ±180 of the matching angle of `hint`.
3. Keep the solution with the smaller `|Δx|+|Δy|+|Δz|`.
4. At gimbal lock (`cos y < 1e-6`), only `x ± z` is defined. Keep `z = hint.z` and solve for `x`, so the angle the
   user did not touch stays where it was.

Editing:
- **Typing or dragging a field** writes `rotation` (the hint) directly, then `q` is rebuilt from it. The hint is the
  source of truth during the edit and `q` is never decomposed back, so nothing drifts. Typing `0, 180, 0` shows
  `0, 180, 0` and not `180, 0, 180`, and values past ±180 (`370`) stay as typed.
- **Rotation gizmo:** `q = start · axisAngle(axis, angle)` → `setOrientation`. The hint moves continuously by the
  closest-solution rule, so a Y drag on an upright object reads `(0, 200, 0)`, not `(180, -20, 180)`. Today
  `GizmoMath.rotateEuler` uses the raw `getEulerAnglesXYZ`, and the display flips.
- **Physics, animation or scripts writing `q` in Play:** the inspector shows the closest Euler to the last value it
  showed, so the numbers change smoothly, even through ±90° pitch.
- **Multi-edit** (`MultiEdit.copyChangedAxes`) and **undo** (`TransformEditTracker`) keep working per Euler axis on
  the hint. Undo restores the hint and `q` is rebuilt from it, exactly as it was authored.

## Scene and prefab format

No format change and no scene version bump. The serialized field stays `"rotation": [x, y, z]` in degrees: it is
the hint, so authored values round-trip exactly. On load, `q` is built from it on first read. Prefab override keys
(`PrefabOverrideKey`: `<node>|Transform|rotation`) and the CLI/MCP `rotation` arguments (`x,y,z Euler degrees`) are
unchanged. A scene saved while physics moved an object stores the closest Euler of its quaternion. That is lossy only
in the last float bit, and only in edit-mode saves of simulated objects.

`docs/design/conventions.md` (lead) gets one line: "Transform stores a quaternion (`orientation`); `rotation` is
its Euler-degrees view, saved in scenes."

## Readers and writers today, with their migration

Found by grep (`graphify affected` has no node for the property `Transform.rotation`): about 90 main files and 75 test
files touch it. Only the sites that **convert** between Euler and quaternion or matrix need a change. Plain authoring
writes (`rotation.y = 180f` in templates, editor commands, camera pitch and yaw) keep working through the hint and
stay as they are.

Kinds of change: **W** = writes a quaternion as Euler: replace with `setOrientation` (removes the lossy round trip).
**R** = rebuilds a quaternion or matrix from Euler: read `orientation` instead.

### ECS (owner skate-ecs, map default for `engine/ecs/**`)
| Site | Kind |
|---|---|
| `ecs/systems/TransformSystem.kt:70` local matrix | R |
| `ecs/GameObject.kt:98-118` `setWorldPose`, `worldMatrix` | W, R |
| `ecs/components/Transform.kt` `lookAt`, `copyFrom`, `reset` | W |
| `ecs/systems/FlickSystem.kt:65-73` | R + W |
| `ecs/systems/MountFollowSystem.kt:53-59`, `MountCarry.kt:47` | R + W, R |
| `ecs/systems/AiSystem.kt:455` | R |
| `ecs/systems/NavAgentSystem.kt:149` (yaw only) | W (`rotationY`) |
| `ecs/systems/TerrainScatterEntitySystem.kt:316, 396, 411`, `ecs/components/ScatterItem.kt:125-134` | R, W |
| `ecs/components/FreeFlyCameraComponent.kt`, `CameraFocusComponent.kt` | none: pitch/yaw authoring stays on the hint |

### PHY (skate-physics)
| Site | Kind |
|---|---|
| `ecs/systems/PhysicsSystem.kt:294` body write-back (the audit's main case) | W |
| `physics3d/WorldPose.kt:56-63` `readLocal`/`writeLocal` | R, W |
| `physics3d/CharacterSync.kt:126` | W |
| `physics3d/VehicleWheelVisuals.kt:49-54` | R + W |
| `ecs/components/RigidBody3D.kt:159`, `CharacterBody3D.kt:131` | R |
| `ecs/systems/DestructionSystem.kt:287-293`, `DebrisSystem.kt:216, 351`, `RuntimeBreaker.kt` | W (*) |

(*) `Destruction`, `Debris` and `RuntimeBreaker` sit in `engine/ecs/systems`, so the map's default owner is ECS. They
are physics by subject, so I propose PHY. The lead decides.

### ANI (skate-animation)
| Site | Kind |
|---|---|
| `ecs/systems/AnimationSystem.kt:326, 342` root-motion yaw | R, W (`rotate(rotationY(delta))`) |
| `ecs/systems/BoneAttachmentSystem.kt:41` → `gameplay/appearance/SocketMath.decompose` | W (decompose into a quaternion) |
| `ecs/systems/CutsceneSystem.kt:109`, `animation/cutscene/Cutscene.kt:64` | none: keyed Euler degrees, authoring |
| `animation/ik/IkTargetPlacement.kt:34`, `ecs/components/IkSetup.kt:79` | W (target placement writes a Transform) |
| `animation/edit/EulerCurves.kt` | none: authoring curves stay Euler, they write the hint |

`engine/animation/**` is not in the ownership map. I give it to ANI by subject.

### GPL (skate-gameplay)
| Site | Kind |
|---|---|
| `gameplay/skate/net/SkaterPredictionModel.kt:32`, `SkaterPredictionStep.kt:74, 103` (yaw) | R, W (`rotationY`) |
| `ecs/systems/FollowCameraSystem.kt:100` | R |
| `gameplay/MotionMath.kt:39` `eulerXYZ` | moves to `EulerMath`, GPL callers switch |
| `gameplay/appearance/SocketMath.kt:15` `trs` | R (after ANI's decompose change) |
| `gameplay/camera/*CameraRig.kt`, `assets/prefab/PrefabsGenerator.kt:279`, `skate/prefabs/Skater.kt` | none: authoring |

### EDT (skate-editor)
| Site | Kind |
|---|---|
| `editor/gizmos/RotationGizmo.kt:81`, `GizmoMath.kt:57, 186-199` `rotateEuler`, `axes` | W, R (gizmo through `setOrientation`, closest Euler) |
| `editor/gizmos/ScaleGizmo.kt:43` | R |
| `editor/commands/scene/placement/ArrayPreview.kt:71` | R |
| `editor/imgui/components/Transform.kt` inspector | none: edits the hint (behaviour above) |
| `editor/commands/scene/CreateLightCommand.kt:25, 39` | **existing bug**: writes radians into the degrees field (new lights tilt 0.8° instead of 45°/90°). Fix to degrees in the same slice |
| `editor/gizmos/EditorCamera*.kt`, `MultiEdit`, `DuplicateRepeat`, `ArrayCommand`, `AlignAlongPathCommand`, `operations/*Ops.kt` | none: Euler authoring and CLI boundary |

### SCR (skate-scripting)
| Site | Kind |
|---|---|
| `scripting/api/ScriptApi.kt:134` `ScriptTransform` | add `orientation: Quaternionfc` + `setOrientation`; `rotation` stays Euler degrees (live, same object) |
| `scripting/runtime/ScriptSpawning.kt:111-130` | R + W |
| `scripting/runtime/PhysicsBindings.kt:84` | R |
| `scripting/host/LuaScriptHost.kt:463`, `completion/ApiIndex.kt:190` | add `orientation` (x,y,z,w table) and its doc |

No change to user scripts. `transform.rotation.y += 90 * dt` keeps working through the sync.

### NET (skate-online)
| Site | Kind |
|---|---|
| `net/Replication.kt:49-73` | R, W: send `orientation` as smallest-three quantized and blend with `slerp`. Today the per-axis "shortest-path blend" is wrong near ±90° pitch. This changes the wire format: bump the protocol version |
| `net/NetBodies.kt:57` | R |
| `net/LagCompensation.kt:65-70`, `net/LoopbackPrediction.kt:212` | snapshot with `copyFrom` (exact `q`), not `Vector3f(t.rotation)` |
| `net/session/NetObjects.kt:47` | none: spawn arguments stay Euler degrees |

### REN (skate-render)
| Site | Kind |
|---|---|
| `ecs/systems/CameraManager.kt:61-63` view matrix (`ecs/systems`: map default ECS, view matrix by subject REN; I propose that ECS do it in slice a) | R |
| `render/capture/CaptureCameraRig.kt:77`, `render/renderer/ThumbnailRenderer.kt:68` | R |

### SMP, CLI, AST
No change needed: templates write Euler authoring values, CLI/MCP arguments stay Euler degrees, and the serializer is
unchanged. `templates/**` may switch the few yaw-from-direction sites to `lookAt` later. That is optional, not a
slice.

## Slices

| Slice | Owner | Content | Needs |
|---|---|---|---|
| ECS-69a | ECS | `Transform.orientation/setOrientation/rotate/rotateWorld/setEulerDegrees`, sync, `EulerMath` (+ `closestEulerDegrees`), TransformSystem, `GameObject` world-pose API, `lookAt`, `CameraManager`. Tests: Euler↔quaternion round trip, last write wins in both orders, no rebuild after `setOrientation`, closest Euler continuity past ±180 and through ±90° pitch, gimbal-lock branch, `copyFrom`/`reset` exactness, scene JSON unchanged (golden) | n/a |
| ECS-69b | ECS | ECS-owned readers and writers above (Flick, Mount*, Ai, NavAgent, TerrainScatter, ScatterItem) | a |
| PHY-x | PHY | PhysicsSystem write-back, WorldPose, CharacterSync, wheel visuals, RigidBody3D/CharacterBody3D, Destruction/Debris/RuntimeBreaker (*). Test: a body pitched to 89–91° keeps a continuous pose (no 180° flip) | a |
| ANI-x | ANI | root-motion yaw, SocketMath decompose → quaternion, IK target placement | a |
| GPL-x | GPL | skater prediction yaw, FollowCameraSystem, retire `MotionMath.eulerXYZ` | a |
| EDT-x | EDT | rotation gizmo through `setOrientation` (closest Euler display), gizmo axes, ArrayPreview, CreateLightCommand degrees bug | a |
| SCR-x | SCR | `ScriptTransform.orientation` (Kotlin + Lua + API index), ScriptSpawning, PhysicsBindings | a |
| NET-x | NET | quaternion replication (smallest-three, slerp, protocol bump), NetBodies, exact snapshots | a |
| REN-x | REN | CaptureCameraRig, ThumbnailRenderer | a |
| QA-x | QA | source guard: no `getEulerAngles*` in `engine/**` outside `EulerMath` and Transform (allowlist for Bvh import and `JointMotors.servoAngles`, which are not Transform) | after the domain slices |

Slices after `a` are independent of each other and may run in parallel. Every behaviour today is kept until each
slice lands, because the Euler path stays valid.

## Not chosen

- **One compile-breaking change of `rotation` to `Quaternionf`.** The compiler would find every site, but it touches
  ~90 files of eight owners in one branch and breaks every user script (`rotation.y += …`). Rejected for the herd's
  merge load and for script compatibility.
- **Quaternion in scene files.** ECS-09 keeps degrees, they are readable in diffs, and authored values round-trip
  exactly through the hint.

## Questions for the human

1. **Keep `rotation` as a live Euler view permanently?**
   - (a) *Recommended:* yes. `rotation` (Euler degrees, live, saved) and `orientation` (quaternion, the source of
     the matrix) both stay, kept in sync as above, and the QA guard stops engine code from round-tripping through
     Euler. Godot has the same pair (`rotation_degrees` / `quaternion`). Scripts and templates are untouched.
   - (b) After the slices, a last ECS slice makes the Euler view copy-only (`eulerDegrees` get/set, field private
     with `@SerialName("rotation")`) and renames the quaternion to `rotation` (Unity/Bevy names). It is closer to
     "Euler only in the inspector", but it breaks user scripts that write `rotation.y` in place (they would
     silently change a copy) and adds one more rename across all owners.
