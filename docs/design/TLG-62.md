# TLG-62: CLI and MCP parity with the editor (audit and design)

Status: **approved by skate-lead, 2026-12-10: Q1 (a), Q2 (a), Q3 (a), Q4 (a), Q5 (a).** Author: skate-tooling.
Q1 revised by the human, 2026-12-13: slices 4 to 9 go to the agents owning each area (EDT-177 ecs, EDT-178 gameplay, EDT-179 vulkan, EDT-180 online, EDT-181 animation, EDT-182 assets, EDT-183 physics) to remove the single-editor bottleneck; they may edit their area's operation file in `editor/operations` and the editor call sites of the commands they route; skate-editor keeps slice 3 and the shared editor code.
Slices filed: TLG-70 (1), AST-78 (2), EDT-175..183 (3-9), TLG-71 (10). Lead's notes for slice 1: the headless
factory is a top-level function or a plain object factory, not a companion (rule 14c); comments follow rule 13
(no task IDs).
Rule: GameEngine.md rule 15 (human, Discord 2026-12-10). Measured on master `7b9a38a36` + master merge of 2026-12-10.

Rule 15 says the CLI and MCP server can do everything the editor can do with project data, **through the same
command or service code the editor uses**. View-only state (layout, camera, selection, theming) is exempt. This note
audits the gap, proposes the shared layer, a guard that keeps parity from drifting, and the slices.

## 1. What the tools do today

| Capability | CLI (`tools/cli`) | MCP (`tools/mcp`) | Code underneath |
|---|---|---|---|
| Create project from template | `create` (all `NewProjectSettings` options) | `create_project` (template only) | `ProjectCreator` (shared with the editor, EDT-59) ✔ |
| Create sample | `sample` | `create_sample` | `ProjectCreator` ✔ |
| Validate project | `validate` | `validate_project` | **CLI-only logic** in `SkateCliService.validate`; the editor has no equivalent |
| Pack assets | `pack [--stats]` | none | `AssetsPacker`, `PackIndexStats` ✔ |
| Export | `export --out` | `export_project` | **second implementation**: validate + `AssetsPacker` + copy `game.bin`. The editor exports through `ProjectExporter` (game jar, launcher, cooked assets, scene selection, compression, Vulkan/OpenGL target) |
| Run a scene headless | `run` | `run_scene` | `SceneManager.openScene` + `scene.update` |
| List scenes / entity tree / one entity | none | `list_scenes`, `list_entities`, `get_entity` | tool-side tree walk + `Serializer.encode` |
| Engine logs | none | `get_logs` | `LoggerService` |
| Open a project | (implicit per command) | (implicit per call) | **CLI-only**: `loadProject`/`loadScenes`/`locate` decode files directly. The editor uses `ProjectManager.prepareProject` + `ProjectFileReader` |
| Any edit (scene, entity, component, asset, settings) | none | none | none |

So the tools cover creation, packing and read-only inspection. They edit nothing, and two of their operations
(export, project loading) already are the second implementation rule 15 forbids.

## 2. How the editor does things

The editor already has a single mutation path, enforced by `UiMutationPipelineGuardTest` and `UndoCoverageGuardTest`:

```
UI (windows, menus, inspectors) --publish--> request event --> ui/handlers/*ActionHandler --> Command --> UndoRedoManager.executeCommand
```

- **~135 command classes** in `editor/commands/**` (animation 6, assetstore 1, editor 5, environment 2, input 4,
  objects 35, project ~49, render 3, scene 10, terrain 7, vcs 13 + their abstract base).
- **26 action handlers** in `ui/handlers` (plus input, event and play-mode handlers), 197 subscriptions. None imports ImGui or LWJGL; they take engine
  services (`Engine`, `ProjectManager`, `SceneManager`, `UndoRedoManager`, `EventSystem`) as constructor parameters.
  Exceptions: `ProjectActionHandler` opens Swing `JFileChooser`s, `MaterialActionHandler` uses tinyfd dialogs,
  `ViewportActionHandler` lives inside `GameViewWindow`.
- Commands are also built **outside the handlers**: `imgui/WindowRegistry` (texture/model import settings),
  `ui/windows/assets/*FileInspector` (config, item, damage type, AI profile, fracture files),
  `animation/clipeditor`, `animation/controllereditor`, `animation/mocap`, `terrain/TerrainEditing`.
- Only 2 commands import UI APIs: `CopyToClipboardCommand` (view-only) and `SaveSceneAsCommand` (file dialog).
- Headless use is already proven in tests: `ProjectLifecycleEndToEndTest` (QA-14) drives `ProjectManager`,
  `ProjectActionHandler`, `ExportWizard` and `ProjectExporter` with no window. It fakes one thing:
  `AssetsManager`'s GPU decoding (`gpuFreeAssets`).

The commands, not the handlers, are the right sharing point: they are the unit of undo, they are what rule 15
calls "the command code the editor uses", and they cover the call sites outside the handlers too.

## 3. Gap table

Legend: ✔ covered, ◐ partial, ⧉ covered by a second implementation, ✘ missing, — exempt (view-only or session state).
"Owner" is the domain that owns the commands (all of `editor/**` is EDT; the column names the expert reviewer).

| Area | Editor entry points (events / call sites) | Commands | CLI | MCP | Owner |
|---|---|---|---|---|---|
| Project create / sample | `ProjectEvent.CreateProjectRequested`, wizard | `CreateProjectCommand` → `ProjectManager.createProject` | ◐ (`ProjectCreator`, not the command) | ◐ (template only) | EDT |
| Project open / close / save | `OpenProjectFileRequested`, `CloseProjectRequested`, `SaveRequested`, `SaveAsRequested`, `LoadLastProjectRequested` | `OpenProjectFileCommand`, `CloseProjectCommand`, `SaveProjectCommand`, `LoadLastProjectCommand` | ⧉ (own loader) | ⧉ | EDT |
| Project settings | 20 `Set*Requested` (graphics backend/quality/MSAA/textures/shadows/LOD, physics backend/rate/solver, collision layers, net, Steam, language, seed, default scene, FPS, icon, splash, fullscreen, vsync) | `ProjectSettingCommands`, `ProjectExportSettingCommands`, `Set*Command` (~20) | ✘ (create-time only) | ✘ | EDT (+PHY, REN, NET) |
| Input settings | `KeyBindingsAction.*`, `InputSettingsAction.*` | `EditBindingsCommand`, `EditProjectActionsCommand`, `SetDeadZonesCommand`, `SetRumbleProfilesCommand` | ✘ | ✘ | EDT (+INP) |
| Project files | `CreateFileRequested`, `RenameFileRequested`, `MoveFileRequested`, `DeleteFileRequested` | `CreateFileCommand`, `RenameFileCommand`, `MoveFileCommand`, `DeleteFileCommand`, `AssetFileOps` | ✘ | ✘ | EDT (+AST) |
| Scenes | `SceneAction.CreateRequested/RenameRequested/DeleteRequested/SaveRequested/SaveAsRequested/ImportRequested` | `CreateSceneCommand`, `RenameSceneCommand`, `DeleteSceneCommand`, `SaveSceneCommand`, `SaveSceneAsCommand` | ✘ | ✘ (read-only `list_scenes`) | EDT (+ECS) |
| Scene tabs | `Open/Close/CloseOthers/CloseAll/ReopenAll`, `SwitchScene` | `Open*`, `Close*`, `ReopenAllScenesCommand`, `SwitchSceneCommand` | — (the session opens what an operation addresses) | — | EDT |
| Entities | `ViewportAction.CreateEmpty/CreateEmptyChild/CreatePrimitive/CreateLight/CreateCamera/CreateUi/Duplicate/Delete/RenameGameObject/Reparent/SetGameObjectEnabled/ResetTransform`, `TransformAction` | `CreateGameObjectCommand`, `CreatePrimitiveCommand`, `CreateLightCommand`, `CreateUiCommand`, `DuplicateGameObjectCommand`, `DeleteGameObjectCommand`, `RenameGameObjectCommand`, `ReparentGameObjectCommand`, `SetGameObjectEnabledCommand`, `TransformCommand`, `UiRectCommand` | ✘ | ◐ (read: `list_entities`, `get_entity`) | EDT (+ECS) |
| Visibility / lock | `ToggleVisibility`, `ToggleLock` | `VisibilityToggleCommand`, `LockToggleCommand` | ✘ | ✘ | EDT (saved in the scene, so not exempt) |
| Components | `ViewportAction.AddComponent/RemoveComponent/RenameComponent/SetComponentEnabled`, `ComponentFieldAction.Edited/Reset/Set` | `AddComponentCommand`, `RemoveComponentCommand`, `RenameComponentCommand`, `SetComponentEnabledCommand`, `SetComponentFieldCommand`, `EditComponentFieldsCommand`, `ResetComponentCommand` | ✘ | ◐ (read) | EDT (+ECS) |
| Prefabs | `SpawnPrefab`, `PrefabAction.*` | `SpawnPrefabCommand`, `ApplyPrefabOverridesCommand`, `RevertPrefabOverrideCommand`, `AddBuiltObjectCommand` | ✘ | ✘ | EDT (+ECS, GPL) |
| Materials / textures / models | `MaterialAction.*`, `TextureApplied`, `DropTexture/DropModel` | `MaterialCommands` (Edit, Assign, SaveMaterialAsset), `SaveMaterialFileCommand`, `ApplyTextureCommand`, `SetRenderModelCommand` | ✘ | ✘ | EDT (+REN) |
| Environment / post / render graph | `EnvironmentAction.*` (12), `PostProcessAction.*`, `RenderGraphAction.*`, `OceanAction`, `WaterAction` | `EnvironmentPropertyCommand`, `EnvironmentToggleCommand`, `SetPostProcessDefaultsCommand`, `SetScenePostProcessCommand`, `RaiseFarPlaneCommand`, `EditWaterWavesCommand` | ✘ | ✘ | EDT (+REN). `SetRenderPassEnabledCommand` — (debug view) |
| Animation | `AnimatorAction.*`, `ApplyAnimation`, clip and controller editors, mocap | `SetAnimator*Command` (4), `CreateIkTargetCommand`, `ApplyAnimationCommand`, `ClipEditCommand`, `ControllerEditCommand`, `Create/Save AnimationClip`, `Create/Save Controller` | ✘ | ✘ | EDT (+ANI) |
| Audio | `AudioAction.*`, `DropSound` | `AddAudioComponentCommand`, `EditAudioComponentCommand`, `EditAudioBusesCommand`, `EditReverbZoneCommand` | ✘ | ✘ | EDT (+AUD) |
| Physics | `JointAction` | `EditJointCommand` (+ project physics settings above) | ✘ | ✘ | EDT (+PHY) |
| Scripts | `ScriptEditorAction.*` | `SaveScriptCommand`, `SetScriptPathCommand`, `EditScriptPropertiesCommand` | ✘ | ✘ | EDT (+SCR) |
| Asset import settings | `WindowRegistry` import panels | `Save{Texture,Model,Sound,Font}ImportSettingsCommand`, `SaveConfigFileCommand` (config, item, damage type, AI profile files) | ✘ | ✘ | EDT (+AST) |
| Engine assets | `EngineAssetAction.*` | `CopyEngineAssetCommand`, `ReplaceWithEngineVersionCommand` | ✘ | ✘ | EDT (+AST) |
| External import | `AssetStoreEvent.ImportRequested`, `CityImportAction.*`, Blender sync | `ImportStoreAssetCommand` (async, network), `AddCityCommand` (OSM, network), `BlenderImporter` (needs Blender) | ✘ | ✘ | EDT (+AST) |
| Terrain | `TerrainAction.*`, brush | `ApplyTerrainPresetCommand`, `SetTerrainStampsCommand`, `CreateTerrainAssetCommand`, `RerollTerrainCommand`, `ClearTrailsCommand`, `UsePaintedBiomesCommand`, `TerrainStrokeCommand` | ✘ | ✘ | EDT (+REN) |
| Bakes | Navigation inspector "Bake", `FractureAction.*` | `NavBakes` (service, ends in a field edit), `GenerateFractureCommand`, `CreateFractureDataCommand` | ✘ | ✘ | EDT (+GPL, PHY) |
| Export | `ProjectEvent.ExportRequested` → `ExportWizard` → `ProjectExporter` | (service) | ⧉ (pack + copy) | ⧉ | EDT (+AST) |
| Validate | none in the editor (export wizard `issues()` covers output, game jar, icon) | — | ✔ CLI-only | ✔ | TLG (move into the shared layer) |
| Version control | `VcsAction.*` (16) | `VcsCommands` (13) | ✘ | ✘ | EDT. Plain `git` covers it for tools; propose exempt, Q5 |
| Undo / redo / history | `UndoRedoAction.*` | `UndoRedoManager` | — (one-shot process) | ✘ (an MCP session is long-lived: it needs `undo`/`redo`) | TLG |
| Play mode | `PlayModeAction.*` | `PlayModeHandler` | ◐ `run` (headless simulation) | ◐ `run_scene` | — (not project data) |
| View-only | selection, clipboard, camera, gizmos, physics/IK debug, full screen, screenshot, windows, layout, theme, console clear | `ToggleIkDebugCommand`, `TogglePhysicsDebugCommand`, `CopyToClipboardCommand`, `ClearLogsCommand`, `SetRenderPassEnabledCommand` | — | — | exempt by rule 15 |

Totals: of ~135 commands, ~12 are exempt (view-only or scene tabs), 13 are VCS (Q5), and **~110 have no CLI or MCP
route**. Two tool operations (export, project load) duplicate editor code. MCP also lags the CLI (no pack, partial
create) and the CLI lags MCP (no entity inspection, no logs): both disappear with a shared registry.

## 4. Shared layer: editor operations

### 4.1 Shape

A new package `com.pafoid.skate.editor.operations` in the root (editor) module. After TLG-61 the root module
stays the editor and the tools keep `project(":")`, so this placement survives the Gradle split.

```kotlin
/** One thing the editor can do with project data, callable from the editor, the CLI and MCP. */
abstract class Operation<A>(
    val id: String,                    // "scene.entity.create", stable, used as CLI name and MCP tool name
    val params: List<OpParam>,         // name, type (string/int/float/bool/json/path/entity/component), required, doc
    val kind: OpKind,                  // QUERY (reads), EDIT (undoable command), FILE (execute-only write), ASYNC
) {
    abstract fun parse(args: JsonObject): A            // tools: JSON / CLI flags -> typed args
    abstract fun run(session: EditorSession, args: A): OpResult
}

sealed interface OpResult { data class Ok(val data: JsonElement); data class Failed(val message: String) }

object EditorOperations { val all: List<Operation<*>> }   // built from per-area lists: ProjectOps, SceneOps, ...
```

- **`run` builds the existing command and executes it through `session.undoRedo.executeCommand`**. It never
  re-implements the mutation. Failure comes from the command's own `ReportsFailure` / `ExecutionTrackedCommand`.
  `ASYNC` waits on `AsyncCommand.getCompletionJob()` with a timeout.
- **The editor calls the same operation.** A handler's `subscribe<X> { …build command… }` body moves into the
  operation's `run`, and the handler becomes `subscribe<X> { SceneOps.createPrimitive.run(session, X.toArgs()) }`.
  The typed `run` is the editor's entry point; `parse` is only for the tools. That leaves one construction site
  per command, which is what the guard (§5) checks.
- **Addressing is explicit.** Editor events often act on the selection; operations take targets instead: scenes
  by name, entities by path (`Parent/Child`, as `get_entity` does today) or GUID, components by registered type name
  (`ComponentRegistry`), fields by name. The editor passes the selection's path/GUID, so selection stays view-only.
- **Generic field edit.** `component.set {entity, component, fields: {name: json}}` decodes each value with the
  component's own serializer (the format `get_entity` already returns), then runs `EditComponentFieldsCommand`.
  One operation covers every inspector field instead of one per component.
- **Queries are operations too** (`project.info`, `scene.list`, `scene.entities`, `entity.get`, `logs`,
  `project.validate`): today's MCP-only and CLI-only reads move here, so both tools get all of them.

### 4.2 Headless session

```kotlin
class EditorSession(val engine: Engine, val projects: ProjectManager, val undoRedo: UndoRedoManager, …)

/** No window, no GL, no ImGui. Top-level, not a companion (rule 14c). */
fun headlessEditorSession(projectFile: File): EditorSession
```

- The editor builds its `EditorSession` from the instances it already owns (`Editor.kt`). The tools call
  `headlessEditorSession`, which opens the project through **`ProjectManager.openProjectFile`**, the editor's
  loader. `SkateCliService.loadProject/loadScenes/locate` are deleted.
- Prerequisite (**AST**): an `AssetsManager` reference-only mode, the production version of the test's
  `gpuFreeAssets`. Models, textures, clips and sounds stay path references (as `PrefabsGenerator(loadAssets =
  false)` already does), and missing files are reported. Without it a headless open uploads to GL and the JVM aborts.
- Bakes that need physics (nav bake) run the session's Bullet world and step `NavBakes.update` until done. The
  CLI's `run` already loads Bullet headless.
- Export: `project.export` drives `ExportWizard` options + `ProjectExporter`, exactly like
  `ProjectActionHandler`'s `ExportRequested` path. The CLI's pack+copy export goes away; `pack` stays as a query on
  `AssetsPacker` (the editor packs through the same class).

### 4.3 CLI and MCP on top

- **MCP:** `tools/list` is generated from `EditorOperations.all` (tool name = id with `.` → `_`, JSON schema from
  `params`). The server keeps one `EditorSession` per opened project (`project.open` / `project.close`) and adds
  `undo`, `redo` and `save`. Edits stay in memory until `save`, as in the editor.
- **CLI:** `skate ops [--area <a>]` lists operations; `skate op <id> <project> [--<param> <value>]…` runs one in a
  fresh headless session and saves the changed scenes and project on success (`--dry-run` skips the save);
  `skate batch <project> <file.jsonl>` runs several in one session. Today's commands (`create`, `validate`, `pack`,
  `export`, `run`, `sample`) stay as aliases of their operations, so nothing breaks for users and docs.
- Neither tool contains mutation logic. Each only maps arguments to `parse`, and `OpResult` to output.

### 4.4 Layering

- `editor/operations/**` imports no `imgui.*`, `org.lwjgl.glfw|opengl|util.tinyfd`, `javax.swing` or `java.awt`
  (new check in the same guard). Dialogs stay in the UI: the UI picks a path, the operation takes it.
- Commands an operation reaches must also be headless. Today that excludes `SaveSceneAsCommand` (file dialog
  inside) and `MaterialActionHandler`'s tinyfd use; both are fixed in EDT slices by moving the dialog to the caller.

## 5. Guard test

`src/test/kotlin/com/pafoid/skate/architecture/CliMcpParityGuardTest.kt`, built on `KotlinSourceScan` like
`UndoCoverageGuardTest`:

1. **Every command has a route.** Collect the concrete `*Command` classes in `editor/commands/**`. Collect the
   command classes constructed in `editor/operations/**`. Each command must be constructed by an operation, or be
   in `exempt` (view-only / session state, each with its reason), or in `pending` (a ratchet list, each entry naming
   the tracker task that will route it). Fails on a new unrouted command and on stale entries in either list, so
   `pending` only shrinks. A new editor command therefore fails the build until it gets an operation or a reason,
   which is rule 15's "same task, or a TLG follow-up".
2. **One construction site.** Outside `editor/operations/**` and `editor/commands/**` (composites), a command in
   neither list may not be constructed: handlers, `WindowRegistry`, inspectors and controllers call the operation.
   This is what makes "no second implementation" checkable. Ratcheted the same way during migration.
3. **Layering** (§4.4): no UI imports in `editor/operations/**`.
4. In `tools:mcp` tests: `tools/list` contains exactly `EditorOperations.all` plus the session tools; in `tools:cli`
   tests: `skate ops` lists every id and every `params` entry parses from flags. Each catches a tool that
   hand-registers or filters operations.

Initial state after slice 1: `exempt` ≈ 12 entries, `pending` ≈ 110 (every command not yet routed), each pointing
at the slice below that routes it.

## 6. Slices

Each slice is one task, ≤ 50 files, at most two domains, independently testable with unit tests (operation `run`
on a headless session + the editor handler now delegating). Order: 1 and 2 first (in parallel), then 3–9 in any
order, 10 last.

| # | Slice | Owner | Contents | Size |
|---|---|---|---|---|
| 1 | Operation framework | TLG (+EDT review; see Q1) | `Operation`, `OpParam`, `OpResult`, `EditorOperations`, `EditorSession` (editor + headless factory); query ops (`project.info`, `scene.list`, `scene.entities`, `entity.get`, `logs`, `project.validate`, `pack`); generated MCP tools + session tools; CLI `ops`/`op`/`batch`, old commands as aliases; `CliMcpParityGuardTest` with full `exempt`/`pending` lists | M |
| 2 | Reference-only assets | AST | `AssetsManager` reference-only mode (promote `gpuFreeAssets`), used by `headlessEditorSession`; QA-14's test uses it instead of its stub | S |
| 3 | Project lifecycle, settings, files, export | EDT | open/save/close/create through `ProjectManager`; ~20 `Set*` settings; input settings; file create/rename/move/delete; `project.export` via `ExportWizard` + `ProjectExporter` (TLG then deletes the CLI's pack+copy, in slice 10); Swing dialogs out of the operation path | L (split 3a settings / 3b lifecycle+files+export if > 50 files) |
| 4 | Scenes and entities | EDT (+ECS) | scene create/rename/delete/save/save-as (dialog out of `SaveSceneAsCommand`); entity create (empty, child, primitive, light, camera, UI), duplicate, delete, rename, reparent, enable, visibility, lock, transform, UI rect | M |
| 5 | Components and prefabs | EDT (+ECS) | add/remove/rename/enable component, generic `component.set` / `component.reset`; prefab spawn/apply/revert, built objects | M |
| 6 | Look: materials, environment, render, water, terrain | EDT (+REN) | material edit/assign/save, texture/model apply; 12 environment properties; post-process; far plane; water/ocean; terrain preset/stamps/asset/reroll/trails/biomes (`TerrainStrokeCommand` takes a stroke as a point list) | L (split 6a/6b) |
| 7 | Animation, audio, physics, scripts | EDT (+ANI, AUD, PHY, SCR) | animator settings, IK target, apply animation, clip/controller create/edit/save; audio component/buses/reverb; joints; script save/path/properties | M |
| 8 | Assets and import | EDT (+AST) | import settings (texture, model, sound, font), config files, engine asset copy/replace, asset store import (async), city import, Blender import | M |
| 9 | Bakes | EDT (+GPL, PHY) | nav bake as an `ASYNC` operation on the session's physics world; fracture data and fracture generation | S |
| 10 | Tool cleanup and docs | TLG | delete `SkateCliService` duplicates (loader, export), `pending` empty, `docs/cli.md` and `tools/mcp/README.md` generated from the registry | S |

After slice 10 the guard's `pending` list is empty and rule 15 is enforced by the build: a new command without an
operation fails `CliMcpParityGuardTest`.

## 7. Questions for the human (answered)

Answered by skate-lead on 2026-12-10: **(a) for all five**, the recommended options below.

1. **Who owns `editor/operations/**`?** (a, recommended) TLG owns the framework files (`Operation`, `EditorSession`,
   registry, guard); each area's operation file belongs to the domain that owns the commands (EDT). (b) EDT owns all
   of it and TLG only owns `tools/**`, so slice 1 moves to EDT.
2. **CLI shape.** (a, recommended) generic `skate op <id>` / `skate ops` / `skate batch` generated from the
   registry, today's commands kept as aliases. (b) a hand-written subcommand per operation (~110 subcommands to
   keep in sync by hand).
3. **CLI saving.** (a, recommended) `skate op` saves changed scenes and the project when the operation succeeds;
   `--dry-run` skips it. (b) nothing is saved unless `--save` is given.
4. **MCP session.** (a, recommended) stateful: `project.open` keeps a session with undo/redo until `project.close`;
   edits are saved by `save`. (b) stateless: every call opens, edits, saves and closes (no undo, slower).
5. **Version control.** (a, recommended) exempt: git already works headless and the VCS commands drive the same
   git; listed in `exempt` with that reason. (b) route the 13 VCS commands as operations too (slice 11, EDT).

## 8. Out of scope

- Editor windows, layout, camera, selection, gizmos, theme, debug overlays (rule 15 exemption).
- Play mode beyond today's headless `run`.
- GPU bakes (environment probes, impostors) run at render time, not on project data.
