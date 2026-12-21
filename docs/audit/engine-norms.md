# Engine norms audit (QA-80)

Where Skate deviates from what mainstream engines do, and whether each deviation looks chosen or accidental.
Audit only; no code was changed. Master at `d9ad20a26` (2026-12-21).

Reference points: **Unity** (GameObject/MonoBehaviour, DOTS for ECS), **Unreal** (Actor/Component), **Godot** (Node
tree), **Bevy** (archetype ECS). "Norm" means what most of them do, or what all of them do when they agree.

Verdicts:
- **Intentional**: a design note or GameEngine.md rule chose it (cited).
- **Planned, unfinished**: a design note set the norm as the target, and the code stops short of it.
- **Unstated**: no note discusses it. It may be fine, but nobody decided it.

Paths are relative to `engine-runtime/src/main/kotlin/com/pafoid/skate/engine/` unless they start with `src/` (editor).

## 1. ECS model

| Aspect | Norm | Skate | Where | Verdict |
|---|---|---|---|---|
| Entity model | Either an object tree with components (Unity classic, Unreal, Godot) or ids with archetype/sparse-set storage (Bevy, Unity DOTS, flecs) | Hybrid: a `GameObject` tree, each object holding a list of `Component` objects, plus systems that iterate cached queries. No archetype storage | `ecs/GameObject.kt`, `ecs/ComponentQuery.kt`, `ecs/systems/System.kt` | **Intentional.** ECS-01 §3 keeps `GameObject` and adds queries; GPL-40 §2 ("the human wants the standard ECS shape": data components, logic in systems) |
| Component mutation | One mutation API that notifies the world (Bevy `Commands`, Unity `AddComponent`) | `GameObject.components` is a public `MutableList`: any caller can add or remove a component without a notification | `ecs/GameObject.kt:59` | **Planned, unfinished.** ECS-01 §3.1 makes the list read-only with member mutators |
| Change tracking | Per-world, per-component-type change ticks (Bevy), per-archetype versions (DOTS) | One global `EcsChanges.version`. Any add or remove anywhere, in any scene (the editor's prefab stage included), makes every query rebuild on its next read | `ecs/ComponentQuery.kt:10` | **Planned, unfinished.** ECS-01 §3.2 has per-scene `structureVersion` and per-class `componentVersion` |
| Component registration | Automatic: reflection or derive (Unity, Godot `ClassDB`, Bevy `register_type`) | Kept by hand in three places: `Serializer` `subclass(...)` (102 entries), the `ComponentType` enum, and the `Component.type` `when` (97 branches). GPL-40 §2.1 lists the three as a checklist for every new component | `assets/serialization/Serializer.kt`, `ecs/components/ComponentType.kt`, `ecs/components/Component.kt:79` | **Planned, unfinished.** ECS-01 §3.1 `ComponentRegistry` ("a unit test asserts every `Component` subclass is registered") |
| Where per-frame logic lives | Systems (Bevy, DOTS), or component `Update` (Unity classic, Godot `_process`); one path per engine | Systems, plus a leftover second path: `GameObjectManager.update` → `GameObject.update` → `Component.update`. Only `NativeScriptComponent.onUpdate` uses it (no main-code caller sets it); `Animator.update` is empty. That path only reaches top-level objects | `ecs/components/Component.kt:71`, `ecs/GameObject.kt:165`, `ecs/systems/GameObjectManager.kt:36` | **Accidental.** ECS-01 S6 ("remove `Component.update`"); GPL-40 §2 (logic in systems) |
| Destroy | Deferred despawn, swept at a sync point (Bevy, Unity `Destroy` at end of frame) | `destroy()` marks `isDead`. Queries hide dead objects, but only `GameObjectManager` removes them, and only from the scene's direct children. A nested dead object appears to stay in its parent's `children` (unverified; see §8) | `ecs/GameObject.kt:177`, `ecs/systems/GameObjectManager.kt:25` | **Planned, unfinished.** ECS-01 S10 and §3.4 ("recursive end-of-frame sweep") |
| Frame phases | PreUpdate / FixedUpdate / Update / PostUpdate (Bevy schedules, Unity player loop) | `SystemPhase` PRE_UPDATE, FIXED_UPDATE, UPDATE, LATE_UPDATE and RENDER, ordered within a phase by `runsAfter`/`runsBefore` (Kahn sort, ties broken by registration order). Matches the norm | `ecs/systems/SystemOrdering.kt`, `ecs/systems/SystemManager.kt` | **Intentional.** ECS-01 §3.5 |
| Ordering vocabulary | One (Bevy system sets, Unity `[UpdateInGroup]`/`[UpdateAfter]`) | Two. The older `ExecutionPriority` EARLY/DEFAULT/LATE still exists and maps onto the phases (56 uses); some systems declare `phase`, others pass `priority` | `ecs/systems/SystemManager.kt:227`, `ecs/systems/System.kt:12` | **Accidental.** ECS-01 §3.5 says "replace `ExecutionPriority` with phases" |
| Systems in edit mode | Off by default; opt in per script (Unity `[ExecuteAlways]`, Godot `@tool`, Unreal "tick in editor") | Every system runs in the editor. Each one opts out of edit mode by checking `scene.isRunning` (60 files do) | e.g. `ecs/systems/PhysicsSystem.kt:509`, `ecs/systems/CharacterMotionSystem.kt:36` | **Unstated.** No note chooses this. Some previews rely on it (particles, day/night, terrain) |
| Object ids | Persistent GUID plus a session instance id (Unity fileID/instanceID) | `GameObject.guid` (saved) plus `uId` (session). Matches the norm | `ecs/GameObject.kt:34-46` | **Intentional.** ECS-34 (undo resolves by GUID) |
| Transform rotation | Stored as a quaternion; Euler angles only in the inspector (Unity, Godot `Basis`, Bevy `Quat`, Unreal `FTransform`) | Stored as Euler XYZ **degrees** (`Transform.rotation: Vector3f`). Physics and IK poses come back as quaternions and are converted to Euler every frame (`getEulerAnglesXYZ`, `asin`/`atan2`), which loses information near ±90° pitch and can flip axes there | `ecs/components/Transform.kt:20`, `ecs/GameObject.kt:98`, `ecs/systems/PhysicsSystem.kt:294`, `physics3d/WorldPose.kt:62` | **Partly intentional.** `docs/design/conventions.md` (ECS-09) chose Euler degrees for serialized data and the editor. It does not discuss storage or the quaternion round trip |
| Units and axes | Y-up right-handed metres (Godot, Bevy). Unity is Y-up left-handed; Unreal is Z-up, centimetres | Y-up, right-handed, metres, forward −Z | `docs/design/conventions.md` | **Intentional** (ECS-09) |

## 2. Scene and prefab model

| Aspect | Norm | Skate | Where | Verdict |
|---|---|---|---|---|
| Scene vs prefab | Godot: one concept (a scene is a prefab). Unity: separate scene and prefab assets. Unreal: levels and Blueprints | Separate `.scene` and `.prefab` files (Unity model). `Scene` is itself a `GameObject` (the root), as in Godot | `ecs/Scene.kt`, `ecs/prefab/*` | **Intentional.** ECS-23 §1 to §3 |
| Prefab instance storage | Only the overrides are stored; the instance is rebuilt from the prefab on load (Unity, Godot) | The scene stores the full instance, plus the overrides and a `templateHash`. On open, an instance whose prefab changed is rebuilt | `ecs/prefab/PrefabInstance.kt`, `PrefabService.kt`, `ecs/SceneManager.kt` (save path) | **Intentional.** ECS-23 §6 Q1(a) and its implementation notes |
| Nested prefabs, variants | Supported by all four (Unity nested prefabs and variants, Godot inherited and instanced scenes, Unreal child Blueprints) | Not supported. A nested instance is saved as a plain copy. There are no variants | `ecs/prefab/PrefabService.kt` | **Intentional for now.** ECS-23 §4 "Out of scope" |
| Structural overrides | Unity and Godot can override added or removed components and children | Property overrides only | `ecs/prefab/PrefabService.kt` | **Intentional for now.** ECS-23 §4 "Out of scope" |
| Prefab edit mode | Isolated stage (Unity prefab mode, Godot scene tab) | Scene tab with a runtime-only sky and sun; Play disabled | `ecs/prefab/PrefabStage.kt`, editor | **Intentional.** ECS-23 §3, §6 Q2 |
| Multiple scenes at runtime | Additive loading and streaming (Unity additive scenes, Unreal level streaming, Godot instancing a scene as a child) | One active scene (`activeSceneIndex`). Other open scenes are editor tabs. Scripts can only switch scenes (`loadScene`). Terrain streams chunks inside one scene | `ecs/SceneManager.kt:53-73,299` | **Unstated.** No note or task mentions additive loading (`issues search additive` finds nothing) |
| Save-format evolution | Migrations or renamed-field attributes (Unity `FormerlySerializedAs`, Godot format upgrades) | None: old scenes are not upgraded | `assets/serialization/Serializer.kt` | **Intentional.** GameEngine.md rule 8 ("No backward compatibility while the engine is a work in progress") |

## 3. Asset pipeline

| Aspect | Norm | Skate | Where | Verdict |
|---|---|---|---|---|
| Identity | GUID in a sidecar (Unity `.meta`, Godot `.import` plus uid, Bevy `.meta`). Unreal uses paths plus redirectors | GUID in a `<file>.meta` sidecar; `AssetRegistry` maps GUID to path; a move carries the sidecar along. Matches the norm | `assets/meta/AssetMeta.kt`, `assets/AssetRegistry.kt`, `src/.../editor/commands/project/AssetFileOps.kt` | **Intentional.** AST-01 §4.1, AST-02 |
| What scenes store | The GUID (Unity, Godot uid, Bevy handle). Unreal stores the path, and keeps references valid with redirectors | Mixed. Terrain, foliage, fracture and navigation assets resolve by GUID (`GuidAssetCache`, `registry.resolve`). Models, materials, particle textures and scripts are `@AssetRef` **path strings** (`3dModel.path`, `RenderComponent.materialPath`, `ParticleEmitter.texturePath`, `ScriptComponent.path`): the picker and drag-and-drop write paths, and `RenameFileCommand` moves the file and its `.meta` without rewriting references. So renaming a model likely breaks every scene that uses it (unverified; see §8) | `ecs/components/AssetRef.kt`, `src/.../editor/imgui/components/AssetRefs.kt`, `assets/data/models/3dModel.kt:11`, `src/.../editor/commands/project/RenameFileCommand.kt` | **Planned, unfinished.** AST-02's "Do" reads "Scenes and prefabs reference GUIDs, not paths"; AST-01 §4.1 "Path becomes only a lookup hint". Verify against AST-01 §4.1 before any change |
| Import step | Import once, cache the processed result in the project (Unity `Library/`, Godot `.godot/imported`, Bevy `imported_assets/`); the editor loads the processed form | The editor decodes source files (Assimp, stb) every time it loads them. Cooked formats (`.skmodel`, KTX2/ASTC, baked fonts) are made **only at export**, and `CookCache` lives only for the process | `assets/loaders/*`, `assets/cooked/*`, `assets/cooked/CookCache.kt` | **Partly intentional.** AST-72 and AST-73 (TLG-12 §6 slices 7 and 8) cook for the game pack. No note decides against an editor-side import cache |
| Folder layout | Free: the user organizes `Assets/` (Unity), `res://` (Godot), `Content/` (Unreal) as they like | Fixed typed folders (`Models`, `Textures`, `Sounds`, `Shaders`, `Materials`, `Scripts`, `Animations`, `Prefabs`, `Fonts`, `Data`), one Asset Browser tab per type | `assets/project/*`, editor Asset Browser | **Intentional.** AST-26 §0.1, §0.2 (human, 2026-11-10) |
| Engine defaults | Built-in assets read-only inside the engine (Unity `Packages/`, Godot built-ins) | `engine:` references, with an override when the project holds a copy; basic shaders are always copied into the project | `assets/defaults/*` | **Intentional.** AST-26 §0.2 Q3, Q9 |
| Async load and unload | Async with ref-counted handles (all four) | Decode on workers, upload on the main thread, ref-counted unload | `assets/loading/*`, `assets/AssetsManager.kt` | **Intentional.** AST-01 §4.2 and §4.3 (AST-03 done) |
| Text formats | Unity YAML, Godot text `.tscn`, Bevy RON | JSON (kotlinx.serialization) | `assets/serialization/*` | **Intentional.** AST-18 (protobuf measured; JSON kept) |

## 4. Render graph

| Aspect | Norm | Skate | Where | Verdict |
|---|---|---|---|---|
| Graph | A compiled frame graph: passes declare the resources they read and write; the graph orders them, culls passes nobody reads, allocates and aliases transient targets, and inserts barriers (Unreal RDG, Unity RenderGraph in URP/HDRP, Frostbite FrameGraph, Bevy render graph) | An **ordered list** run in `addPass` order. `RenderPass.inputs`/`outputs` exist, but only `RenderGraph.info()` reads them (for the editor's Render Graph panel). They drive no ordering, culling or allocation. Passes own their own framebuffers | `render/graph/RenderGraph.kt:16-63`, `render/renderer/passes/RenderPass.kt:15-18` | **Planned, unfinished.** REN-01 §1.5 item 4 names the gap; REN-01 §2.2 and §3 step 4 target "topological order, transient render targets, skip passes whose outputs are unused". REN-12 §1 later lists "a new render graph or resource aliasing" as a non-goal; no later note picks it back up |
| Draw submission | Extract a frame snapshot, then sort draw items by key (all four) | `SceneFrame` extraction, instancing, sort layer | `render/renderer/passes/SceneFrame.kt`, `MeshInstancing.kt`, `render/state/SortKey.kt`, `DrawQueue.kt` | **Intentional.** REN-01 §2.2, REN-03 done |
| Backend abstraction | RHI (Unreal RHI, Unity GraphicsDevice, Bevy wgpu) | `RhiDevice`/`RhiCommandList`; GL, GL ES and (parked) Vulkan backends | `render/rhi/**` | **Intentional.** REN-12 |
| Lighting path | Forward+ or deferred (Godot Forward+, Unity URP Forward+/Deferred, Unreal deferred) | Forward (no G-buffer) | `render/renderer/passes/GeometryPass.kt` | **Unstated**, and fine for the scale of games targeted. Listed for completeness only |

## 5. Input

| Aspect | Norm | Skate | Where | Verdict |
|---|---|---|---|---|
| Actions | Named actions bound to devices, stored as data (Unity Input System action assets, Unreal Enhanced Input, Godot Input Map) | `ActionMap` with `ActionBinding`; project actions in `Assets/Data/input.actions.json`; profile overrides; rebinding with conflict handling. Matches the norm | `input/ActionMap.kt`, `input/*` | **Intentional.** INP-03, INP-11 |
| Contexts | Mapping contexts with priority (Unreal), action maps you enable and disable (Unity) | A push/pop context stack with priorities and blocking modes | `input/*` | **Intentional.** INP-10 |
| Local multiplayer devices | Any device can join a player slot, keyboard included (Unity `PlayerInputManager`) | Gamepads only, one per player; keyboard and mouse are never a player slot; slots stable across hot-plug | `input/PlayerSlots.kt` | **Intentional.** INP-34 "Origin" (human rule, 2026-12-17) |
| Polling vs fixed step | Input sampled once a frame; edges buffered for the fixed step (Unity "process events in fixed update", Bevy `FixedUpdate` with `ButtonInput`) | Input is read in PRE_UPDATE. Character motion (`CharacterMotionSystem`) runs in UPDATE and writes body velocities and impulses, which physics consumes at the next fixed step. No press buffering for the fixed step exists | `ecs/systems/CharacterMotionSystem.kt`, `input/*` | **Unstated.** It works while gameplay stays in UPDATE. A press read from FIXED_UPDATE could be lost or doubled when a frame runs 0 or 2 fixed steps |

## 6. Physics stepping

| Aspect | Norm | Skate | Where | Verdict |
|---|---|---|---|---|
| Fixed step | Accumulator, fixed dt, capped catch-up steps (Unity 50 Hz with "Maximum Allowed Timestep", Godot 60 ticks/s, Bevy 64 Hz) | Accumulator in `SystemManager`. Default 1/60 s, per project via `physicsFPS`. At most 5 steps per frame; the accumulator is clamped after that. The backend steps exactly once per call (Bullet `update(dt, 0, …)`, Jolt `update(dt, 1, …)`). Matches the norm | `ecs/systems/SystemManager.kt:12-73`, `physics3d/bullet/BulletPhysics3D.kt:677`, `physics3d/jolt/JoltPhysics3D.kt:498` | **Intentional.** ECS-01 §3.5, PHY-17 "Decision summary" (fixed step unchanged) |
| Interpolation | Optional per body (Unity) or global (Godot 4.4) | Always on: `fixedStepAlpha` blends the last two physics poses into the Transform (`PhysicsFrameSystem`) | `ecs/systems/SystemManager.kt:84`, `ecs/systems/PhysicsSystem.kt:239-300` | **Intentional.** PHY-17 "Decision summary", PHY-19 |
| Backends | One per engine (Unity PhysX, Unreal Chaos, Godot Jolt or Godot Physics) | Bullet, Jolt or Simple, chosen per project behind `IPhysics3D` and `Physics3DFactory` | `physics3d/IPhysics3D.kt`, `physics3d/Physics3DFactory.kt` | **Intentional.** PHY-05, PHY-17 (approved) |
| Pause | Time scale 0 stops fixed steps (Unity) | `SystemManager.paused`: no fixed steps, no accumulated time, no catch-up on resume | `ecs/systems/SystemManager.kt:25-64` | **Intentional.** `docs/design/pause-semantics.md` |
| Pose write-back | Physics writes a quaternion into the transform | The pose goes through an Euler conversion (§1, Transform rotation) | `ecs/systems/PhysicsSystem.kt:294` | See §1 |

## 7. Editor conventions

| Aspect | Norm | Skate | Where | Verdict |
|---|---|---|---|---|
| Transform tools | Q/W/E/R select/move/rotate/scale (Unity, Godot; Unreal W/E/R) | Q/W/E/R | `src/.../editor/data/EditorInputMappings.kt:22-25` | Matches the norm |
| Viewport camera | Hold RMB + WASD to fly, F to frame the selection (Unity, Unreal) | Same; Shift+F frames everything; Home resets the camera | `EditorInputMappings.kt:9-20`, `src/.../editor/ui/handlers/EditorInputHandler.kt:88` | Matches the norm |
| Duplicate, rename, delete | Ctrl+D, F2, Del | Ctrl+D, F2, Del | `src/.../editor/data/EditorShortcuts.kt:101` | Matches the norm |
| Play | Unity Ctrl+P and Unreal Alt+P run in the editor; Godot F5 runs a separate process | F5 (Godot's key), running in the editor process on a snapshot that is restored on Stop (Unity's model) | `EditorInputMappings.kt:9`, `ecs/ScenePlaySnapshot.kt` | **Unstated** mix. Harmless; listed because F5 suggests to a Godot user that Play runs in a separate process |
| Undo | Command or property-diff stack (Unity `Undo`, Godot `UndoRedo`) | `Command` classes through the service layer, resolved by GUID; guarded | `src/.../editor/commands/**`, `UiMutationPipelineGuardTest` | **Intentional.** copilot-instructions "UI mutation pipeline", ECS-34 |
| Edit-mode simulation | Off by default (see §1, Systems in edit mode) | On by default | see §1 | **Unstated** |
| Asset Browser | Folder tree that mirrors disk (all four) | One tab per asset type | editor Asset Browser | **Intentional.** AST-26 §0.1, EDT-69 |
| Headless parity | Partial elsewhere (Unity batch mode, Godot `--headless`) | Everything the editor does with project data is also in the CLI and MCP | `tools/cli`, `tools/mcp` | **Intentional**, beyond the norm. GameEngine.md rule 15 |
| Long operations | Background with a progress bar | Coroutines off the UI thread with progress | editor | **Intentional.** GameEngine.md rule 10 |

## 8. Unverified suspicions (for the owners)

These come from reading the code, not from a failing test. Each needs a repro before it goes to `docs/bugs.md`.

1. **ECS:** a destroyed object that is not a direct child of the scene is never removed from its parent's
   `children` (`GameObjectManager.update` sweeps only `scene.children`). Queries hide it, but it may stay in memory
   and be written by an edit-mode save. Repro to try: add a child to a cube, call `destroy()` on the child in Play,
   check `cube.children` after a frame; then the same in edit mode, followed by a save.
2. **AST:** renaming a model in the Project window breaks every scene that uses it, because `3dModel.path` keeps
   the old path and `RenameFileCommand` rewrites no references. Repro to try: Feature Showcase, rename a model used
   there, reopen the scene, and see whether the mesh is missing.

## 9. Recommended changes (questions for the human)

One decision each, recommended option first. Everything else in §1 to §7 is either the norm already or an
intentional choice I would keep.

1. **Transform rotation storage.** `Transform.rotation` is stored as Euler degrees, and every physics and IK pose is
   converted to Euler each frame, which loses information near ±90° pitch.
   - (a) *Recommended:* store a quaternion, and show and edit Euler degrees in the inspector (Unity, Godot, Bevy and
     Unreal all do this). Scene files may keep degrees (ECS-09). Owner ECS, with PHY and ANI adopting it.
   - (b) Keep Euler storage, and document the ±90° pitch limit for physics-driven objects.
2. **Asset references in scenes.** Model, material, texture and script fields store paths, although AST-02 says
   scenes reference GUIDs.
   - (a) *Recommended:* store the GUID in `@AssetRef` fields, and show the path in the inspector (finishes AST-01
     §4.1). Renames and moves stop breaking scenes.
   - (b) Keep paths, and make rename and move rewrite references in every scene and prefab (Unreal's redirector
     approach).
3. **Systems in edit mode.** All systems run in the editor, and 60 files opt out by hand with `scene.isRunning`.
   - (a) *Recommended:* add `System.runsInEditMode` (default `false`), let `SystemManager` skip the others outside
     Play, and delete the per-system checks (Unity `[ExecuteAlways]`, Godot `@tool`).
   - (b) Keep the per-system checks.
4. **Render graph.** The "graph" is an ordered list, and the reads and writes it declares only feed the editor
   panel.
   - (a) *Recommended:* finish REN-01 §2.2 without aliasing: order and validate passes from their declared reads
     and writes, and skip passes whose outputs nobody reads. Transient-target aliasing waits until Android memory
     needs it.
   - (b) Keep the ordered list, delete the unused `inputs`/`outputs`, and stop calling it a graph.
5. **Leftover ECS paths.** `Component.update` / `GameObject.update` (only `NativeScriptComponent.onUpdate`, which no
   main code sets), the `ExecutionPriority` enum next to `SystemPhase`, the public mutable `components` list, and
   the three hand-kept component registrations.
   - (a) *Recommended:* one ECS cleanup task per item, as ECS-01 §3.1 and §3.5 planned (rule 8: delete unused paths).
     Order: remove `Component.update`, merge `ExecutionPriority` into `phase`, add the `ComponentRegistry` with its
     completeness test, then make `components` read-only.
   - (b) Leave them as they are.
6. **Editor-side import cache.** The editor re-imports source models and textures with Assimp and stb on every load;
   cooked formats exist only for export.
   - (a) *Recommended:* measure first. A QA or AST task times opening the Feature Showcase cold and warm, and a cache
     like Unity's `Library/` is designed only if loading is slow. Respects the stabilization phase (no new feature
     work).
   - (b) Design an editor import cache (`.skmodel` and KTX2 beside the project, reused across sessions) now.
