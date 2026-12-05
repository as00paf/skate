# GPL-40: ECS-standard player and skater control (design note)

Status: **approved** by the human on 2026-11-25 (decisions in §11).
Origin: human, 2026-11-25 (stabilization phase, GameEngine.md step 3). Folds in **GPL-34** (PlayerController
inspector) and **ANI-34** (foot IK editable, walk fix). Paths are relative to `src/main/kotlin/com/pafoid/skate/`;
new files are marked **(new)**.

## 1. Problem (what the code does today)

| Piece | Where | Smell |
|---|---|---|
| `PlayerController` | `engine/ecs/components/PlayerController.kt` | Serialized fields are only `behaviorId`, `configPath`, `waterResponse`. Everything else is `@Transient` runtime state: `ground`, `groundTag`, `stepAhead`, `wasGrounded`, `footIk`, `footTargets`, `state`, and a lazily created `behavior` object. Config, ground state, foot IK and a behavior factory live in one component. |
| `CharacterBehavior` / `SkateBehavior` / `LocomotionBehavior` | `engine/gameplay/`, `game/player/SkateBehavior.kt` (500 lines) | A stateful object with hidden state (`SkateContext`, `StateMachine`, `SkateTrickInput`, `landedTricks`, `lastLanded`, `mounted`). It is reached through `controller.behavior` by `PlayerMotionSystem`, `PhysicsSystem`, `FollowCameraSystem`, `MountFollowSystem`, `SpotCameraSystem`, `SkateHudSystem`, `CharacterAnimationDriver`, and by `as? Mountable` / `as? SkateBehavior` casts. None of its state is serialized, shown in the inspector, snapshotted by Play, or predictable by `SkaterPredictionModel` without re-running the behavior. |
| Tuning | `*.character.json` through `CharacterConfigs`, path in `PlayerController.configPath` | Not in the component, so GPL-34 needs a path picker plus a second editor for the file. |
| `PlayerMotionSystem` | `engine/ecs/systems/PlayerMotionSystem.kt` (265 lines) | Does input sampling, intent building, behavior update, velocity/yaw apply, ground snapping, mount placement, respawn, foot IK driving and animation driving in one `update`. |
| `PhysicsSystem.probeGround` | `engine/ecs/systems/PhysicsSystem.kt:457` | A physics system writes into `PlayerController` (ground, tag, step, foot targets). |
| `InputStateComponent` | `engine/ecs/components/InputStateComponent.kt` | Already a component, but it is `@Serializable` only "for scene compatibility", is written by `CharacterInputSampler` called from `PlayerMotionSystem.update` (not by an input system), and has only on-foot character fields. The skate-specific intent (`SkateIntent`, `SkateTrickInput`) is a separate path that reads `ActionQuery` inside the behavior. |
| Foot IK | `engine/gameplay/ik/FootIk.kt`, `FootIkConfig` is `@Serializable` but held in a `@Transient` var | Not editable, not saved, and off by default (`enabled = false`) since round 41a because the walk looks distorted. |

Why it matters: the human wants the standard ECS shape (data components, systems that read and write them,
everything serialized and visible in the inspector), and "every engine feature must be represented and
configurable in the editor" (GameEngine.md). Today a designer cannot see why the skater is in `BAIL`.

## 2. Target shape

Rules for every new piece:
- A **component is plain serializable data** (`@Serializable`, no logic beyond trivial derived getters, no
  references to behavior objects). Runtime-only fields are `@Transient` but still shown read-only in the
  inspector (debug) so state is visible while playing.
- A **system** owns the logic; it reads and writes components through cached `query(...)`. Pure math stays in
  `engine/gameplay/**` classes that take and return plain values (unit-testable without a window or GL).
- **No `controller.behavior`.** State machines run inside systems and keep their state in components
  (`state` enum or id string + `stateTime`).
- Engine/game split (`EngineGameLayeringGuardTest`): generic locomotion, ground, mount, foot IK and input state
  in `engine/`; skateboarding (tricks, grinds, manuals, combo, stance) in `game/`.

### 2.1 Components

All in `engine/ecs/components/` unless marked **game**. Each needs a `Serializer.kt` `subclass(...)`, a
`ComponentType` entry, a `Component.type` branch, an inspector layout and `component.<Type>.*` strings (+ `.tooltip`,
EN+FR, in `editor/components`), as `ComponentRegistrationGuardTest` and the tooltip tests require.

| Component | Serialized (tuning) | Runtime (`@Transient`, shown read-only) | Replaces |
|---|---|---|---|
| `PlayerController` (kept, slimmed) | `enabled`, `waterResponse`, `respawnDelay` | none | the marker role; all runtime fields move out |
| `InputStateComponent` (reworked, see §3) | `source` (`LOCAL` / `NONE` / `NETWORK`, for NET-01), `actionBindings` | move, look, held/pressed edges, `actions` map | `InputStateComponent` + `CharacterInputSampler.sample` in the motion system |
| `LocomotionComponent` | walk/run/sprint speeds, accel, turn rate, jump impulse, coyote time, air control, crouch, look tuning (`LookTuning` folds in) | `state`, `stateTime`, `velocityTarget` | `LocomotionBehavior` + `LocomotionConfig` + `configPath` |
| `GroundStateComponent` | `GroundConfig` (probe heights, snap distance, slope limit, step up, `footOffset`, `sampleRadius`) | `ground` (`GroundInfo`), `groundTag`, `stepAhead`, `wasGrounded`, `isGrounded`, `airTime` | `PlayerController.ground*`, `behavior.ground`, `PhysicsSystem.probeGround` writes |
| `MountRiderComponent` | `mountTargetName` (object ref, `GameObjectRef`), `mountOffset`, `rideHeight`, `cameraPreset` | `mounted`, `mountDistance` | `Mountable`, `MountMath` data, `findMountObject` by name |
| `FootIkComponent` | `enabled`, `weight`, `legs` (bones, lateral), `ankleHeight`, `probeUp/Down`, `maxReach`, `rampSeconds`, `activeBelowSpeed`, `hipDrop` | `targets: List<FootTarget>`, `appliedWeight`, resolved bones | `PlayerController.footIk/footTargets`, `FootIkBinder` cache in `PlayerMotionSystem` |
| `CharacterAnimationComponent` | state-to-clip map, `blendTimes`, controller parameter names written | `state`, last request | `behavior.animationBlendTimes`, `animationParameters`, `CharacterAnimationDriver` state |
| **game** `SkateStateComponent` | `SkateControllerConfig` sections (push, brake, turn, ollie, grind, manual, tricks, input tuning, `preferredStance`) as nested `@Serializable` data | `state` (`SkateState`), `speed`, `airborneTime`, `fallSpeed`, `landingImpact`, `manualAngle`, `grindType`, `manualType`, `fakie`, `spinTurn`, `trick`, `trickTime`, `nearGrindable` | `SkateBehavior`, `SkateContext`, `StateMachine` instance state |
| **game** `SkateComboComponent` | `comboWindow`, scoring tuning | `chain`, `landedTricks`, `lastLanded`, `timeLeft` | fields of `SkateBehavior` and `Combo.kt` state |
| **game** `SkateTrickInputComponent` | flick thresholds, scheme id | flick recognizer state, `frame` | `SkateTrickInput` instance |
| **game** `SpotCameraComponent` (or fold into `FollowCameraComponent` settings) | `enabled`, spot radius, blend | active spot | state held in `SpotCameraSystem` |

Standalone `*.character.json` files stay as **optional presets** (a button "Load preset…" / "Save as preset…" copies
values into/out of the components); they are no longer referenced at runtime. This keeps the existing
`assets/Data/*.character.json` content useful and keeps `SkaterPredictionModel` loading a config for NET (see §8).

### 2.2 Systems and order

Phases follow `SystemPhase`; ordering through `runsAfter` / `runsBefore` (`SystemOrdering.resolve`).

| # | System | Phase | Reads | Writes |
|---|---|---|---|---|
| 1 | `InputStateSystem` **(new, engine)** | PRE_UPDATE | `InputStateComponent`, `InputReader`/`ActionMap` | `InputStateComponent` (all fields). Leases input contexts for `LOCAL` sources (replaces `inputSampler.leases`). |
| 2 | `SkateIntentSystem` **(new, game)** | PRE_UPDATE after 1 | `InputStateComponent.actions`, `SkateTrickInputComponent`, `SkateStateComponent.config.input` | `SkateTrickInputComponent.frame`, `SkateStateComponent.intent` |
| 3 | `GroundProbeSystem` **(new, engine)** | FIXED_UPDATE before physics step | `GroundStateComponent`, body, collision mask | `GroundStateComponent` (runtime fields). Moved out of `PhysicsSystem`; uses its `sphereCast`/`raycast` query surface, so `PhysicsSystem` no longer imports `PlayerController`. |
| 4 | `LocomotionSystem` **(new, engine)** | UPDATE | input, ground, `LocomotionComponent`, camera basis | `LocomotionComponent` runtime, a `MotionIntent` on the body (below) |
| 5 | `SkateStateSystem` **(new, game)** | UPDATE, replaces 4 for objects that have `SkateStateComponent` | intent, ground, mount, `SkateStateComponent` | `SkateStateComponent` runtime, `MotionIntent`, mount request |
| 6 | `CharacterMotionSystem` **(new, engine)** | UPDATE after 4/5 | `MotionIntent`, `GroundStateComponent` | body velocity, yaw, impulse (the `apply`/`applyGround` code of `PlayerMotionSystem`) |
| 7 | `MountSystem` **(new, engine)** | UPDATE after 6 | `MountRiderComponent`, body, mount body | mount placement and physics state (`snapRiderOnto`, `syncMount`); `MountFollowSystem` keeps its visual role |
| 8 | `RespawnSystem` **(new, engine)** | UPDATE | `PlayerController`, `WaterEntered`, start pose | body, state reset event `CharacterRespawned` |
| 9 | `FootIkSystem` **(new, engine)** | LATE_UPDATE before animation solve | `FootIkComponent`, `GroundStateComponent`, `SkeletonComponent`, body speed | `FootIkComponent.targets` (raycasts), `Animator.ik` |
| 10 | `CharacterAnimationSystem` **(new, engine)** | UPDATE after 4/5 | state components, `CharacterAnimationComponent` | `Animator` requests and parameters |
| 11 | `FollowCameraSystem`, `SpotCameraSystem`, `SkateHudSystem`, `InteractionSystem`, `BuoyancySystem` (existing) | unchanged phases | read the new components instead of `controller.behavior` | unchanged |

`MotionIntent` is a small `@Transient` data component (`desiredVelocity`, `targetYaw`, `yawRate`, `snapYaw`,
`impulse`) that replaces `CharacterMotion`. Behaviors become *the system that writes it*; the body applier is a
separate system. This is the seam that lets a non-skate game add a driving or swimming system without touching
the skater.

State machines: `StateMachine<S, C>` (`engine/gameplay/StateMachine.kt`) stays as a pure helper, but is created
per update from the component's `state` and `stateTime`, so no machine instance outlives a frame. The transition
table is a static value (like `SkateBehavior.buildMachine()` today, parameterized by the component's config).

## 3. InputStateComponent

### 3.1 Contract

| | Today | Proposed |
|---|---|---|
| Writer | `CharacterInputSampler.sample`, called by `PlayerMotionSystem.update` | **`InputStateSystem` only** (PRE_UPDATE). A network driver (NET-01) or a script may write it when `source != LOCAL`. No other system writes it. |
| Readers | `PlayerMotionSystem.buildInput`, `FollowCameraSystem` (`cameraLook`) | `LocomotionSystem`, `SkateIntentSystem`, `FollowCameraSystem`, `FirstPersonCameraSystem`, `InteractionSystem`, `SkateHudSystem` (hints only). |
| Generic actions | fixed fields (`jump`, `sprint`, ...) plus `ActionQuery` handed to the behavior | fixed fields for the built-in `CharacterActions` **plus** a generic `actions: Map<String, ActionValue>` (down, pressed, released, value) filled for every action id the entity declares in `actionBindings`. Game systems read `state.action("skate.ollie")`, never the `InputReader`. |
| Persistence | serialized "for compatibility" | tuning fields serialized (`source`, `actionBindings`, `deadZone` override); per-frame values are `@Transient`. |
| Contexts | leases held by behavior through `ActionQuery` wishes | `contexts: List<String>` serialized on the component (the contexts this entity needs active), leased by `InputStateSystem` while the object is enabled. This is exactly the "InputContext component" INP-11 Q4 deferred, and SCR/INP follow-ups (`pushContext`) keep working. |

Fields: `moveDirection`, `cameraLook`, `jumpPressed/Held`, `sprintPressed`, `crouchPressed`, `mountPressed` stay
(consumers and tests keep working); new: `actions`, `contexts`, `source`.

### 3.2 INP-11 project input actions

INP-11 (in progress, `docs/design/INP-11.md`) defines project actions in `Assets/Data/input.actions.json`, loaded
into the `ActionMap`. The component feeds from the same map: `actionBindings` lists action ids; `InputStateSystem`
resolves each id through `InputReader.isActionDown/wasActionPressed/actionValue`. So a project-defined action
("fire") reaches any system through `InputStateComponent.actions` with no Kotlin. Action fields on components use
the INP-12 `@InputActionRef` picker once it lands. INP-11 itself is unchanged; GPL-40 depends only on the
`ActionMap` and `InputReader` API that exists today. Ordering risk: INP-11 and GPL-40 touch
`CharacterInputSampler`/`ActionPresets`; GPL-40 slice 1 must land after INP-11's loader merges, or rebase on it
(see Q4).

`CharacterInputSampler` is deleted; its leases class `InputContextLeases` moves into `InputStateSystem`.
`InputGameAgnosticGuardTest` is kept: the engine input system still does not name skate actions.

## 4. Foot IK as an inspector-editable component (ANI-34)

- `FootIkComponent` replaces `PlayerController.footIk`. `FootIkConfig`/`LegIk` become the component's fields
  (`legs` is a list edited with add/remove, each bone a `HumanoidBone` dropdown or a raw bone name picked from the
  `SkeletonComponent`).
- Inspector sections: **Enable** (toggle, global `weight` 0..1, `rampSeconds`), **When to apply** (`activeBelowSpeed`
  m/s, "only grounded", "not while mounted"), **Legs** (bones, `lateral`, `probeUp/Down`, `maxReach`,
  `ankleHeight`), **Pelvis** (`hipDrop` follow of the lowest foot, `hipSmoothing`), **Debug** (draws probe rays,
  `FootTarget` positions, resolved bones; read-only `appliedWeight`, per-leg `valid`). Strings and tooltips EN+FR
  in a new `component.FootIkComponent.*` set; the debug overlay uses the editor gizmo/debug draw path.
- **Walk distortion (to confirm by reproduction in slice 6, hypotheses from reading `FootIk.kt` and
  `PhysicsSystem.probeGround`):**
  1. Targets are computed in FIXED_UPDATE from the body position but applied after the animation pose of a
     different frame, so while moving the target lags the foot (stale target against a moving pose). Fix: compute
     targets in LATE_UPDATE from the current body pose, after the animator evaluates.
  2. The IK weight stays 1 while walking, so the planted foot fights the walk cycle's foot lift. Fix: weight
     scaled by `1 - smoothstep(activeBelowSpeed)`; full IK when standing, fading out while walking and running.
  3. No pelvis offset, so the two-bone solve over-stretches the leg on uneven ground. Fix: `hipDrop`.
  Default: `enabled = true` for the Skater once the walk is verified, with `activeBelowSpeed` ~ 0.5 m/s (human to
  confirm, Q5).
- The solve (`TwoBoneIkConstraint`, `FootPlacement`, `FootIkBinder`) is reused; only ownership and the call site
  change.

## 5. GPL-34 folded in

GPL-34 asked for a behavior dropdown, a `configPath` asset ref and a water response section on
`PlayerController`. With the split, there is no behavior id and no config path to pick: each component is edited
directly (every tuning field is a normal inspector field) and `PlayerController` keeps only `waterResponse` and
`respawnDelay`. GPL-34 is closed by slice 2 (`PlayerController` + `LocomotionComponent` inspector). The
"behavior dropdown" becomes the **Add Component** menu (Locomotion, Skate State, Mount Rider, ...), which is how
a game picks its character type. `CharacterBehaviors` registry is removed.

## 6. Migration of saved scenes and prefabs

GameEngine.md rule 8: **no backward compatibility and no migrations/upgrade-on-load while the engine is a work in
progress; the human recreates content.** So the proposal does not add migration code:

- Bump `FileKind.SCENE` and `FileKind.PREFAB` `currentSchema` (`engine/assets/serialization/SchemaMigrations.kt`).
  Older files then fail with `OutdatedSchemaException` and the existing "recreate it" dialog (no silent
  half-load of a `PlayerController` with `behaviorId`/`configPath` that no longer exist).
- Regenerate the **default content** in the same slice that changes each component (rule 8: keep default projects
  current): `PrefabsGenerator.spawnSkater` and the `Skater` prefab class, the default scenes, the CLI/MCP
  templates (`templates/SkateGameTemplate.kt`, `EmptyTemplate.kt`), and any `.prefab`/`.scene` bundled in resources.
- `CharacterConfigs`/`*.character.json` presets keep loading (they are data presets, §2.1), so the skater's tuned
  values are not lost: the generator fills the components from `Assets.Configs.SKATER_CHARACTER`.
- Fallback if the human wants user content preserved (Q1): a one-shot offline converter (a CLI command, not
  load-time code) that rewrites old `PlayerController` JSON into the new components. Not proposed by default.

## 7. MainScene and Feature Showcase impact

- **MainScene** (`PrefabsGenerator` default scene): the Skater entity changes from
  `Transform, RenderComponent, Animator, SkeletonComponent, RigidBody3D, BoxCollider3D, InputStateComponent,
  PlayerController, InventoryComponent, EquipmentComponent` to the same plus `LocomotionComponent`,
  `GroundStateComponent`, `MountRiderComponent`, `SkateStateComponent`, `SkateComboComponent`,
  `SkateTrickInputComponent`, `FootIkComponent`, `CharacterAnimationComponent`. The Skateboard keeps its own
  components; the mount link is the `MountRiderComponent.mountTargetName` ref. Camera entities
  (`FollowCameraComponent(targetName = "Skater")`, `FirstPersonCameraComponent`) are unchanged.
- **Feature Showcase** (`game/samples/FeatureShowcase.kt`): uses `Skater.DEFAULT_ANIMATIONS` and
  `Skater.CONTROLLER_PATH` (animation upper-body mask demo, netcode demo with `SkaterPredictionModel`). Both keep
  working; the demos that spawn a controlled skater are updated to the new components, and each new user-visible
  piece gets a labeled demo (rule 8): **[Gameplay] Foot IK** (a stair/ramp patch with the IK toggle and debug on),
  **[Gameplay] Input state** (a cube driven by `InputStateComponent` with a project action, no script), and
  **[Gameplay] Locomotion without skate** (a second character with only the engine components, proving the
  engine/game split).
- **Play snapshot** gains correctness: runtime state is `@Transient`, so a Play restart resets it exactly as
  today; with components the editor can show it while playing.
- HUD, spot camera and pause menu keep their behavior, reading `SkateStateComponent` and `SkateComboComponent`.

## 8. Cross-domain impact (reported, not done by GPL-40 slices)

| Domain | Need |
|---|---|
| EDT | Inspector layouts for the new components (list editors for `legs`, `actionBindings`, `contexts`; object ref pickers; debug overlay for foot IK targets). Depends on EDT-107/108 in progress. |
| INP | INP-11 loader merged first (Q4). `InputStateSystem` replaces the sampler (INP owns `CharacterInputSampler`, `InputContextLeases`, `ActionQuery`; GPL-40 slice 1 needs INP's review). |
| ANI | `Animator` parameter wiring: `CharacterAnimationSystem` writes the same parameter names as `writeAnimationParameters` today. ANI-34 is folded into slice 6. |
| ECS | `System` ordering for the nine new systems; component add/remove at runtime in the inspector. |
| NET | `SkaterPredictionModel` currently builds a `SkateBehavior`-like model from `SkateControllerConfig`; it must read `SkateStateComponent` config instead. NET-01 `source = NETWORK`. |
| SCR | Script API reads `InputStateComponent` fields and writes `actions`; no change expected. |
| QA | Guards: no system outside `InputStateSystem` writes `InputStateComponent`; no `engine/` import of `game/`; no `controller.behavior`. |

## 9. Slice plan

Each slice is one task, ends green (`test`), and leaves the game playable. IDs are proposals; GameEngine.md is
edited only by the lead.

| Slice | Content | Tests (no window / GL) | Owner |
|---|---|---|---|
| **GPL-40a** | `GroundStateComponent` + `GroundProbeSystem` (moved from `PhysicsSystem`); `PlayerController` stops holding ground fields; the camera and other systems read the new component. | Ground probe with a fake raycast writes the component; `PhysicsSystem` has no `PlayerController` import (guard). | GPL |
| **GPL-40b** | `InputStateComponent` rework + `InputStateSystem` (actions map, contexts, source, `actionBindings`); delete `CharacterInputSampler`. | Fake `InputReader`: fields, edges, project action id, context lease on enable/disable, `NETWORK` source untouched; guard "only `InputStateSystem` writes". | GPL, INP review |
| **GPL-40c** | `LocomotionComponent` + `LocomotionSystem` + `CharacterMotionSystem` + `MotionIntent`; remove `LocomotionBehavior`/`CharacterBehaviors` for on-foot; preset load/save of `*.character.json`. Inspector for `PlayerController` + `LocomotionComponent` closes **GPL-34**. | Pure `LocomotionMath` cases (speed, accel, turn, jump, coyote) moved from existing tests; component serialization round-trip; inspector registration guards. | GPL, EDT |
| **GPL-40d** | `MountRiderComponent` + `MountSystem` + `RespawnSystem` (water bail, spawn tag, start pose). | Existing `MountPoseTest`, `WaterRespawnsTest`, `SkateWaterBailTest` ported to the components. | GPL |
| **GPL-40e** | **game:** `SkateStateComponent`, `SkateComboComponent`, `SkateTrickInputComponent`, `SkateIntentSystem`, `SkateStateSystem` replacing `SkateBehavior`; HUD, spot camera, follow camera, `SkaterPredictionModel` read components. | Every state transition and motion value test of `SkateBehavior` ported 1:1 (same inputs, same outputs) before deleting it; combo and HUD tests (`SkateHudSystemTest`, `PauseMenuParityTest`) stay green. | GPL, NET review |
| **GPL-40f** | `CharacterAnimationComponent` + `CharacterAnimationSystem`; animator parameter parity. | `SkateAnimationParametersTest`, `AnimatorCharacterParametersTest` unchanged in behavior. | GPL, ANI review |
| **GPL-40g** (= **ANI-34**) | `FootIkComponent` + `FootIkSystem` (LATE_UPDATE targets, speed-scaled weight, hip drop), inspector + debug view, strings EN+FR, default on for the Skater once the walk is verified. | `FootPlacement` and weight-ramp math tests; `SkaterFootIkTest` ported; a "walk does not move targets while speed > threshold" case. | ANI + GPL, EDT |
| **GPL-40h** | Schema bump, regenerate default scenes/prefabs/templates, Feature Showcase demos, docs (`docs/animation/skater-controller.md`, `docs/design` index), delete `PlayerController` transient fields and `CharacterBehaviors`. | `StringTablesTest`, `EditorStringKeysTest`, `ComponentRegistrationGuardTest`, CLI `CreateTemplatesTest`/`SampleTemplatesTest`, a MainScene "loads and the skater moves on Play" headless test. | GPL, TLG |

Order: a → b → c → d → e → f → g → h. a and b are independent of each other and can run in parallel. Until e lands,
`SkateBehavior` keeps working through a temporary adapter (`SkateStateSystem` is the target; the adapter is
deleted in e, not kept). Total is large; the human can stop after c and keep the skater on the old path, since
a to c leave the skate behavior untouched.

## 10. Risks

- **Behavior parity** of the skater (500 lines of state logic) is the main risk. Mitigation: port the existing
  tests first, run old and new side by side in a test on recorded input sequences (golden: same states and
  velocities frame by frame) before deleting `SkateBehavior`.
- **Netcode prediction** (`SkaterPredictionModel`) shares the config; keep the pure step function shared by the
  system and the model.
- **Many small components** raises the cost of spawning a character: provide a "Character (Skater)" prefab and an
  "Add Character" menu entry so no one adds nine components by hand.
- **Inspector work** depends on EDT-107/108, which the stabilization order finishes first.

## 11. Decisions (human, 2026-11-25)

1. **Saved scenes and prefabs:** rule 8, no migration and no converter. MainScene, the Skater prefab and the Feature
   Showcase are updated by hand in the same PR as the rewrite.
2. **Input:** one `InputSampleSystem` reads the INP-11 project actions and writes `InputStateComponent`; all other
   systems only read it.
3. **Component split:** approved as proposed (§2.1); keep the skate components separate.
4. **Foot IK default:** off until the walk is verified; the distortion is fixed inside the rewrite (ANI-34), then the
   default is revisited.
5. **Not asked, recommended option applies:** components own the tuning and `*.character.json` become optional
   presets; INP-11's loader lands before GPL-40b; slices a to c, then human test, then d to h.

## 12. GPL-40b as built (for skate-input review)

Slice b landed as `engine/ecs/systems/InputSampleSystem.kt` (the §11.2 name; §2.2/§3 call it `InputStateSystem`).

- **Writer.** `InputSampleSystem` (PRE_UPDATE, after `InputSystem`) is the only writer of the runtime fields of
  `InputStateComponent`; `InputStateWriterGuardTest` fails on any other `src/main` file that assigns them, writes
  `sampled` or calls `reset()` on an input state. `CharacterInputSampler` is deleted; the preset application
  (`ActionPresets`, on scene start and after a revision change) moved into the system.
- **Component.** Serialized: `source` (`LOCAL` / `NONE` / `NETWORK`), `actionBindings` (action ids), `contexts`
  (context ids). Per-frame values stay `@Transient` (this closes **INP-16**: no per-frame field is serialized, so it
  needs no key; a read-only debug view of the live values is the generic ECS-24 rule, EDT). New:
  `actions: Map<String, ActionValue>` (`down`, `pressed`, `released`, `value`) and `action(id)`.
- **Empty `actionBindings` samples every action of the `ActionMap`** (code, presets and INP-11 project actions).
  Assumption made so existing scenes and the Skater prefab keep working without listing the skate actions; a
  non-empty list samples only those ids. *Review:* keep this default, or require explicit lists once the INP-12
  `@InputActionRef` picker exists?
- **Released edge** is computed by the system from the previous frame's `down` (`InputReader` has no
  `wasActionReleased`). *Review:* INP may prefer to add it to `InputReader` so scripts get the same edge.
- **Contexts.** Declared `contexts` are leased while the object is enabled, top level and the scene plays; a project
  context (`ProjectActions.context(id)`) gives its priority and blocking, any other id gets priority 0 and
  `CONSUME_BOUND`. `InputContextLeases` is reused as a helper inside the system (not inlined). Behaviors still ask
  for contexts through `ActionQuery.holdContexts` (the skate riding context); `PlayerMotionSystem` routes that to
  `InputSampleSystem.holdContexts(state, …)`, which leases them under a second owner per state. Leases are keyed by
  identity (the component is a data class, so two fresh states are `equals`).
- **Same-frame context change.** A changed wish re-samples that state at once, so the rest of the frame reads input
  under the new contexts, as when behaviors read the device directly (the frame a rider steps on, Shift is already
  a push; `SkateInputContextTest.aRide_…` is unchanged). *Review:* this is the one place the system writes outside
  its own update.
- **`ActionQuery` for behaviors** now reads `InputStateComponent.actions` (`InputSampleSystem.actionsFor`), never the
  `InputReader`. It is a bridge until GPL-40e removes behaviors.
- **Look tuning** is still read from `PlayerController.behavior.look`; it moves to `LocomotionComponent` in GPL-40c.
- **`NETWORK`** states are never touched and hold no contexts; **`NONE`** states are reset each frame; a disabled
  component (`enabled = false`) is reset and holds nothing.
- **Open for EDT:** `actionBindings` and `contexts` are `List<String>`, which the generic inspector cannot draw yet;
  allowlisted in `component-inspector-allowlist.txt` with labels and tooltips (EN+FR) already in `ecs.properties`.
- **Stale doc for INP:** `docs/testing/INP-10.md` still names `CharacterInputSampler`.

## 13. GPL-40c as built

- **Components.** `LocomotionComponent` (engine): the on-foot tuning as flat fields (look sensitivities included, so
  the generic inspector draws everything) plus `animations` (state → clip; allowlisted until it moves to
  `CharacterAnimationComponent` in GPL-40f), and `@Transient` `state`, `stateTime`, `previousState`, `speed`,
  `airborneTime`, shown read-only in its inspector. `MotionIntent` (engine, runtime only, added by the systems when
  missing) replaces `CharacterMotion` between the deciders and the applier. It is a registered component and so
  shows in Add Component until ECS-24 hides code-only components.
- **Logic.** `LocomotionBehavior` is deleted. `LocomotionStep` (pure, engine/gameplay) runs the on-foot rules on a
  component and rebuilds its `StateMachine` from the component each update (`StateMachine.restore`); the rules it
  uses are in `LocomotionMath`. `LocomotionConfig` stays only as the preset file format (and the skater config's
  `onFoot` section); `LocomotionPresets` reads and writes it, keeping the rest of a game config on save.
- **Systems** (UPDATE, in this order): `PlayerMotionSystem` (water bail and respawn for every player, foot IK, and
  the behavior adapter for players with a game behavior) → `LocomotionSystem` (players with no behavior) →
  `CharacterMotionSystem` (applies the intent: velocity, ground following and hover, yaw, impulse; and, until
  GPL-40d, the mount snap and sync). `CharacterMotionSystem` runs before `PhysicsFrameSystem` and
  `MountFollowSystem`, which used to rely on running after `PlayerMotionSystem`.
- **The skater until GPL-40e.** `SkateBehavior` implements `WalksWithLocomotion`: the adapter hands it the entity's
  `LocomotionComponent`, and on foot it calls the same `LocomotionStep` on it. So the Skater's walk is tuned in the
  inspector and its state is visible, while riding is untouched. Without a component (old saved scenes, unit tests)
  it walks on a private copy of its config's `onFoot`.
- **Registry.** `CharacterBehaviors` no longer registers an on-foot behavior. A blank `behaviorId` (the new default)
  means none; an unknown id logs a warning and also gives none (it used to fall back to locomotion).
  `PlayerController.behavior` is nullable and re-created when the id or config path changes, so the GPL-34
  dropdown takes effect at once. Removing the registry entirely is still GPL-40h.
- **Inspector (closes GPL-34).** `PlayerController`: behavior dropdown (registered ids + None), then the generic rows
  (config path as asset ref, water response). `LocomotionComponent`: preset row (load from any Data file, drop
  target; Save writes back to a project preset, disabled for `engine:` presets), the tuning rows, the read-only
  runtime section. Loading a preset copies only the on-foot values: the ground values stay on
  `GroundStateComponent` (another component, another undo step). Saving includes them.
- **Look tuning** is read by `InputSampleSystem` from `LocomotionComponent` (defaults without one);
  `CharacterBehavior.look` is gone.
- **Not done here** (kept for later slices): `respawnDelay` on `PlayerController` (no consumer yet), the schema bump
  (GPL-40h), the Feature Showcase demo "Locomotion without skate" (GPL-40h).

## 14. GPL-40d as built

- **Component.** `MountRiderComponent` (engine): serialized `mountTargetName` (`@GameObjectRef`; blank = no mount),
  `range`, `mountOffset`, `rideHeight`, `startMounted`, `cameraPresets` and the walk/ride camera distance and height
  (flat fields, so the generic inspector draws them); `@Transient` `mounted` (starts as `startMounted`, also on
  `reset()`), `mountDistance`, `mountSpin`, shown read-only (mounted, distance) in its inspector. It replaces the
  `Mountable` interface, which is deleted: `CharacterMotionSystem` (hover at ride height), `MountFollowSystem`,
  `FollowCameraSystem` (camera preset, only when `cameraPresets` is on) and foot IK read the component.
- **Who decides, who places.** The game logic decides when to get on and off: until GPL-40e the skater's toggle stays
  in `SkateBehavior`, which implements `RidesMount` (the adapter hands it the entity's component, like
  `WalksWithLocomotion`; without one, old scenes and unit tests, it rides a private copy built from its config by
  `SkateControllerConfig.mountRider()`). Its `mounted` and range are the component's; it copies the trick spin to
  `mountSpin`. The adapter writes `mountDistance` before the behavior runs. A plain character with a Mount Rider
  and no behavior never mounts in this slice (no engine toggle; add one with a generic mount action if a game needs it).
- **`MountSystem`** (UPDATE, after `CharacterMotionSystem`, before `PhysicsFrameSystem` and `MountFollowSystem`): on
  the intent's `MOUNT` request it snaps the rider onto the deck, then carries a ridden mount (kinematic, collides
  with nothing) or leaves a free one dynamic. It consumes `MotionIntent.mount`. `findMountObject` moved here.
- **`RespawnSystem`** (UPDATE, before `PlayerMotionSystem` and `LocomotionSystem`): listens to `WaterEntered`
  (wired by `EngineWiring.connectWater`, which now takes it), counts the bail down and respawns at the spawn point
  or the Play start pose. The countdown is `PlayerController.respawnIn` (`@Transient`, shown in its inspector while
  pending); `WaterRespawns` is now a stateless helper over it. `PlayerController.respawnDelay` (serialized) is the
  minimum wait: the wait is the longer of it and the behavior's own bail (the skater's recovery time), so the
  default 0 keeps the old timing. The Play start poses stay a system cache (not character state).
- **`PlayerMotionSystem`** is down to the behavior adapter and foot IK (foot IK moves in GPL-40g).
- **Skater prefab:** gets `config.mountRider()` (camera framing on). No saved scene or prefab in the repo holds a
  `PlayerController`, so nothing else is regenerated; the schema bump stays in GPL-40h.

## 15. GPL-40e as built

- **Components (game, `game/player/`).** `SkateStateComponent`: the riding tuning as editable nested sections (`input`,
  `push`, `ride`, `air`, `grind`, `manual`, `bail`, `tricks`, `spotCamera`, `prediction`; their fields are now `var`) plus
  `preferredStance`, `skeletonConfig`, `animations`, `blendTimes`; `@Transient` the old `SkateContext` (state,
  stateTime, previousState, speed, air time, fall speed, trick, fakie, spin, manual balance...) and this frame's
  `intent` and `mountRequest`. Its inspector adds a read-only Runtime section (state, time in state, speed, air time,
  trick, fakie, manual balance). `SkateComboComponent`: `linkWindowSec`; runtime chain, link window, last result, landed
  trick count and last landed trick (`ComboTracker` is now a stateless view over it). `SkateTrickInputComponent`:
  `schemeId` (blank = the pause menu's scheme); runtime the trick reader (`SkateTrickInput`, its stick history and
  flick recognizer stay one object) and this frame's result. All start from `skater.character.json`
  (`SkateStateComponent.of`, `SkateComboComponent.of`), which is only a preset now.
- **Registration outside `engine/`.** The engine's serializer could only list engine components, and `engine/` must not
  import `game/` (`EngineGameLayeringGuardTest`). New `GameComponents` registry (engine): the game registers its
  components in `SkateGameplay.register()`, and the `Serializer` adds every registered one to its polymorphic module,
  rebuilding it when the registry grows (the exported game makes its `Engine` before it registers). Not done: the
  **Add Component** menu still lists only `ComponentType` (reported to EDT); the skate components come with the
  Skater prefab.
- **Logic.** `SkateStep` holds the riding rules of the former `SkateBehavior` 1:1 (same transitions, priorities, hooks
  and motion), with the component as the state machine's context; the machine is restored from the component and
  written back each call. `SkateCharacter` is a stateless view over the five components (state, combo, trick input,
  mount rider, locomotion) with the old behavior's API (`mounted`, `state`, `trick`, `airSpin`, `manualBalance`,
  `combo`...): `readIntent` is the intent system's work, `advance` the state system's, `update` both in order (tests).
- **Systems (game).** `SkateIntentSystem` (after `RespawnSystem`): mount toggle against the board distance, the skate
  input context while riding, trick reading, `intent`. `SkateStateSystem` (before `PlayerMotionSystem`,
  `LocomotionSystem`, `CharacterMotionSystem`, `MountSystem`): applies the mount request, walks with `LocomotionStep`
  off the board or rides with `SkateStep`, writes the `MotionIntent` and drives the animator (blend times and
  parameters). Both are added by `SkateGameplay.install`. `LocomotionSystem` skips a player whose intent another
  system already wrote this frame (generic; any game system can drive a character that way).
- **Engine seams, no game names.** `RespawnParticipant` (`RespawnSystem.addParticipant`): the skate state system bails
  the skater (BAIL, combo lost, recovery time as the wait) and resets it on respawn. `WritesAnimationParameters` and
  `ProvidesSkeletonConfig` (component traits): the Animator window's "Written by the character" list and the skeleton
  config come from `SkateStateComponent`. `CharacterAnimationDriver.drive` has an overload taking blend times and a
  parameter writer.
- **Removed.** `SkateBehavior`, `SkateContext`, the skate registration in `CharacterBehaviors`, and the bridge
  interfaces `WalksWithLocomotion` and `RidesMount`. The Skater prefab's `PlayerController` names no behavior. The
  generic behavior path (`PlayerController.behaviorId`, `CharacterBehaviors`, the adapter in `PlayerMotionSystem`)
  ships no behavior any more and is deleted in GPL-40h with the rest of `PlayerController`'s transient fields.
- **Readers.** HUD (`SkateHudSystem`, `ControlHints`), `SpotCameraSystem` and `SkaterPredictionStep` read the
  components (the prediction step uses the stepped object's `SkateStateComponent` tuning when it has one, else the
  model's config; NET review).
- **Tests.** Every `SkateBehavior` test ported with the same inputs and expectations (`SkateCharacterTest`, ex
  `SkateBehaviorTest`; `SkateComboBehaviorTest`, `SkateTricksTest`, `SkateInputContextTest`, `MountTest`,
  `SkateAnimation*Test`, `SkaterInspectorPlaybackTest`), the scene rigs run the real systems (`CharacterSystemsChain`
  now includes them). `SkateHudSystemTest` and `PauseMenuParityTest` unchanged in expectations.
- **Saved content.** A scene saved before this slice has a `PlayerController` naming the `skate` behavior and no skate
  components: its skater only walks (rule 8, no migration; create a new project or respawn the Skater prefab). The
  schema bump stays in GPL-40h.

## 16. GPL-40f as built

- **Component (engine).** `CharacterAnimationComponent`: serialized `blendTimes` (clip or controller state → fade
  seconds; the skater's come from its preset through the Skater prefab, moved off `SkateStateComponent`);
  `@Transient` the last driven `state`, this frame's `requestedState`, `clip`, `remount` (a mount change) and
  `floats` (the parameters written this frame). Its inspector shows the blend times and, read-only, the state, clip
  and parameters. A character without one gets it added at runtime (`CharacterAnimationComponent.of`, like
  `MotionIntent`), with no blend times.
- **System (engine).** `CharacterAnimationSystem` (UPDATE, after `PlayerMotionSystem` and `LocomotionSystem`, before
  `IkSetupSystem` and `AnimationSystem`; `SkateStateSystem` declares it runs before it) is the only writer of
  `Animator` requests, blend overrides and parameters, through `CharacterAnimationDriver.apply` (the old `drive`
  rules unchanged: request on a state change or a mount change, blend time per clip or `DEFAULT_BLEND`, floats
  every frame). The state systems only write the component: `LocomotionSystem` the request, `SkateStateSystem` the
  request and `SkateCharacter.writeAnimationParameters(setFloat)`. The behavior adapter (`PlayerMotionSystem`)
  no longer animates (below).
- **Deviation: the state-to-clip maps stay on the state components** (`LocomotionComponent.animations`,
  `SkateStateComponent.animations`). One character has two state sets with the same names and other clips (on-foot
  IDLE `idle`, riding IDLE `ride_idle`), so one map keyed by state name cannot hold both; the state system picks
  the clip and puts it in the request. The parameter list the Animator window offers stays on the component that
  writes the values (`WritesAnimationParameters`), so it cannot list a name nothing writes.
- **Removed.** `PlayerController.state` (now `CharacterAnimationComponent.state`), the `CharacterAnimationDriver.drive`
  overloads, `SkateStateComponent.blendTimes` and `SkateCharacter.animationBlendTimes`. From `CharacterBehavior`:
  `animationBlendTimes`, `animationParameters` and `writeAnimationParameters`, and the behavior-animation path of
  `PlayerMotionSystem` (a behavior's motion is still applied, its animation is not), and the behavior fallback of
  `CharacterAnimationDriver.writtenParameters`. No behavior has shipped since GPL-40e, so per rule 8 (no backward
  compatibility while the engine is a work in progress; human, 2026-11-29, after the ANI review) this path is not
  kept working. The rest of `CharacterBehavior` and `PlayerController`'s transient fields go in GPL-40h.
- **Tests.** `SkateAnimationParametersTest` and `AnimatorCharacterParametersTest` unchanged. `SkateAnimationPipelineTest`,
  `SkateAnimationFromDiskTest` and `SkaterInspectorPlaybackTest` run the component path (`SkateCharacter.animate` in
  the test rigs = state system + animation system); new `CharacterAnimationSystemTest`, a walker test in
  `LocomotionSystemTest`, and a MainScene-from-disk test where the saved Skater walks and rides through the real
  systems and its saved component drives the skater controller.
- **Saved content.** A scene saved before this slice has no `CharacterAnimationComponent`: its characters get one at
  Play with no blend times (the skater's controller fades are then the controller's own). The Skater prefab and
  MainScene of a new project carry it. No schema bump (GPL-40h).

## 17. GPL-40g (= ANI-34) as built

- **Cause of the distorted walk (found by reading and confirmed by the outcome tests).** The old targets were
  absolute points probed *beside the body* (body position + `lateral` along the heading), applied at weight 1 while
  walking. A walk cycle swings each foot forward and back, so the solve pinned both feet beside the hips and cancelled
  the stride. §4's hypotheses 1 and 2 are both symptoms of that; 3 (no pelvis offset) was also true.
- **Fix: targets are offsets of the animated foot.** `TwoBoneIkConstraint.relative`: the target is added to the end
  bone's pre-IK position in the same solve (`IkPass`, `sourceEnd`), so the foot keeps the clip's motion and only moves
  up or down by the ground's height difference from the character's floor (the model origin). On flat ground the pose
  is unchanged. `BoneOffsetConstraint` (new, `IkRig.boneOffsets`) lowers the pelvis by the lowest leg's offset
  (`hipDrop`), before the legs solve. Both are animation primitives, usable by any character.
- **Component (engine).** `FootIkComponent`: saved `weight`, `rampSeconds`, `activeBelowSpeed` (0.5 m/s),
  `speedFade` (0.5 m/s), `onlyGrounded`, `notWhileMounted`, `legs` (`LegIk` root/mid/end, humanoid slots or bone
  names, edited in the list editor), `probeUp`, `probeDown`, `maxReach`, `pelvisBone` (`HIPS`), `hipDrop`,
  `smoothing`, `debugDraw`; on/off is the component's own enabled toggle. `@Transient` per-leg state (resolved
  bones, probe, hit, offset, weight), `appliedWeight`, `pelvisOffset`, `resolvedPelvis`, `speed`, `frozen`, shown
  read-only under **Runtime**. EN+FR strings for every field and tooltip.
- **System (engine).** `FootIkSystem` (LATE_UPDATE after `TransformSystem`): per character, binds the legs and the
  pelvis to the rig (rebinds when the legs or pelvis bone are edited; a removed component takes its constraints),
  reads the animated pose (`IkRig.sourcePose`, the pre-IK pose of the last solve), probes the ground under each
  foot and eases the offsets (`smoothing`) and weights (`rampSeconds`) for the next solve in `AnimationSystem`.
  Weight = `weight` x `1 - smoothstep(activeBelowSpeed, activeBelowSpeed + speedFade, speed)`, 0 when off, airborne
  or mounted; above `activeBelowSpeed` the targets hold still. Debug view: probes, hits, targets, solved legs and
  pelvis drop through the engine's debug lines.
- **Deviations from §2.1/§4.** `lateral` and `ankleHeight` are gone (the probe is under the animated foot, and the
  foot keeps its animated height above the ground); `hipSmoothing` is the shared `smoothing`; "only grounded" and
  "not while mounted" are two booleans; bones are text fields (slot or name), no dropdown, with the resolved bones
  listed under Runtime.
- **Removed.** `FootIkConfig`, `FootTarget`, `FootPlacement.compute`, the old `FootIkBinder.update`,
  `PlayerController.footIk`/`footTargets`, the foot target code in `GroundProbeSystem` and the foot IK in
  `PlayerMotionSystem`.
- **Default.** On for the Skater (the prefab adds the component): on flat ground it does not change the pose and it
  is faded out at walking speed, so the walk plays as authored; standing on uneven ground the feet are planted.
  Q5 (0.5 m/s) kept; the human confirms the look in `docs/testing/GPL-40g.md`.
- **Tests.** `FootIkTest` (probe, weight ramp, speed factor, smoothing, hip drop, binder, relative solve keeps the
  stride, pelvis offset), `FootIkSystemTest` (flat ground untouched, uneven ground planted, live toggle and retune,
  targets hold still above the threshold, airborne/mounted, removal, debug view), `SkaterFootIkTest` ported (james
  rig, the Skater through `FootIkSystem` + `AnimationSystem`), and a MainScene-from-disk test on real physics.

## 18. GPL-40h as built

- **Removed (rule 8).** `CharacterBehavior`, the `CharacterBehaviors` registry and the behavior adapter
  `PlayerMotionSystem`; `PlayerController.behaviorId`, `configPath`, the cached behavior and `reloadConfig`; the
  behavior hooks in `RespawnSystem` (bail and respawn now come only from `RespawnParticipant`s) and `SkeletonConfigs`
  (the skeleton config comes only from a `ProvidesSkeletonConfig` component); the Behavior dropdown of the
  `PlayerController` inspector and its strings; `configPath` in `AssetPaths.PATH_KEYS`. `PlayerController` keeps
  `waterResponse`, `respawnDelay` and the runtime `respawnIn` (shown in the inspector while a respawn is pending).
- **Kept.** `CharacterInput` and `CharacterMotion` are the data the state steps exchange (`LocomotionStep`,
  `SkateStep`), now in `engine/gameplay/CharacterMotion.kt`.
- **Ordering.** Without `PlayerMotionSystem`: `RespawnSystem` runs before `LocomotionSystem`; `CharacterMotionSystem`
  and `CharacterAnimationSystem` after it; `PhysicsFrameSystem` after `CharacterMotionSystem`; `SkateStateSystem`
  before locomotion, motion, mount and animation.
- **Schema.** `FileKind.SCENE` 3 and `FileKind.PREFAB` 2: older files fail with `OutdatedSchemaException` (§6). The
  default scenes and templates are generated from code (`Skater` prefab, `PrefabsGenerator`, `SkateGameTemplate`), so
  a new project gets format 3 with the Skater of §7.
- **Feature Showcase.** `[Gameplay] Walker (engine components only)` in the Animation area: input state (source
  None, so the free-fly camera's WASD does not move it; Local in Play to walk it), player controller, ground state,
  locomotion and character animation, no game component. The §7 foot IK demo is the MainScene ledge (GPL-40g); the
  input state demo is folded into the walker.
- **Tests.** `MainScenePlayTest` (a new project's MainScene saved at schema 3 with no behavior fields, decoded and
  played on Bullet: the skater walks, mounts and pushes off), `FeatureShowcaseWalkerTest`, `SchemaMigrationsTest`
  (schema 2 scenes are outdated), guards shrunk (`EngineGameLayeringGuardTest` legacy set,
  `EngineWaterWiringGuardTest`).
