# Duplicated code audit (QA-79)

Date: 2026-12-21, master at `95e2d99dd`. Scope: main sources of the root project (editor, templates), `engine-runtime`,
`engine-desktop`, `tools/cli`, `tools/mcp` and `services/online`. Tests are out of scope.

Paths are relative to `src/main/kotlin/com/pafoid/skate/` of their module, as in GameEngine.md.

## Method

1. **Pattern search** for JSON handling: every `Json { ... }` instance, every extension or helper on
   `JsonObject`/`JsonElement`/`JsonObjectBuilder`, inline accessor chains (`obj["k"]?.jsonPrimitive?.contentOrNull`,
   `(obj["k"] as? JsonPrimitive)?.contentOrNull`, ...), hand-rolled escaping, and `readText` + `decodeFromString`.
2. **graphify** (`graphify explain`) on the shared helpers that already exist (`engineJson`, `storeJson`,
   `CharacterConfigs`, `GameAutomationConfig`, `PlaySceneRestart`), to see who uses them and who reinvents them.
3. **Clone detector.** Auto mode refused downloading `jscpd` from npm, so a small detector was written for this
   audit (Python, kept outside the repo). It strips comments, imports and lines with only braces, replaces string and
   number literals, collapses whitespace, hashes every window of 8 such significant lines, and merges matching windows
   into maximal runs. These are type-1/2 clones of 8 or more significant lines. It found 156 runs. Excluded as noise:
   `ApiIndex.kt` (data tables), `FastNoiseLite.kt` (port of third-party code), `CliDocs`/`McpDocs` (prose), and the
   string lists in templates.

Every swap marked **exact** below replaces a `Json` instance with a shared one whose settings are identical, so
encoded bytes and decode behaviour stay the same, and so do saves and on-disk files. No finding here changes what a
field persists.

## 1. JSON handling (primary)

### 1.1 Lenient parsers: 16 private `Json { ignoreUnknownKeys = true }` in 15 files

All 16 are the same instance. Most of them only decode. `TileSources.json`, `DestructionSystem.SAVE_JSON` and
`SkateMcp.json` also encode, so they need an instance with exactly these settings: `engineJson` would change their output.

| File | Owner | Instance |
|---|---|---|
| editor/animation/mocap/MocapProcess.kt | EDT | `json` |
| editor/assetimport/blender/BlenderImporter.kt | EDT | `reportJson` |
| editor/assetimport/osm/OsmData.kt | EDT | `json` |
| editor/assetimport/osm/map/TileSources.kt | EDT | `json`, `tileJson` (two in one file; `json` encodes) |
| editor/assetstore/convert/UsdConverter.kt | EDT | `json` |
| editor/assetstore/providers/ProviderJson.kt | EDT | `storeJson` (already shared by 4 providers) |
| editor/ui/windows/osm/NominatimSearch.kt | EDT | `json` |
| editor/operations/CurrencyOps.kt, QuestOps.kt, ShopOps.kt, WeaponOps.kt | GPL (area ops) | `setJson` ×4 |
| engine/animation/mocap/Landmarks.kt | ANI | `json` |
| engine/assets/loaders/GltfReferences.kt | AST | `json` |
| engine/ecs/systems/DestructionSystem.kt | PHY (verify: destruction system) | `SAVE_JSON` (encodes saves) |
| mcp/SkateMcp.kt | CLI | `json` (encodes JSON-RPC) |

**Helper:** `val lenientJson: Json = Json { ignoreUnknownKeys = true }` in
`engine-runtime` `engine/assets/serialization/EngineJson.kt`, next to `engineJson` (AST). `storeJson` becomes an alias
or is removed.

### 1.2 Eleven re-declarations of `engineJson`

`engineJson` (`EngineJson.kt`: `prettyPrint`, `encodeDefaults`, `ignoreUnknownKeys`) exists so callers stop building
their own. graphify shows only 5 main-source importers. These files declare the identical config privately (**exact**):

| File | Owner |
|---|---|
| engine/gameplay/achievements/AchievementDefinition.kt | GPL |
| engine/gameplay/currency/CurrencyDefinition.kt | GPL |
| engine/gameplay/currency/ShopService.kt | GPL |
| engine/gameplay/quests/QuestDefinition.kt | GPL |
| engine/gameplay/weapons/WeaponDefinition.kt | GPL |
| engine/gameplay/CharacterConfigs.kt (public `json`, reused as a de facto shared instance by `DamageTypes.kt` and `templates/WeaponSamples.kt`) | GPL |
| engine/animation/graph/AnimationControllerAsset.kt | ANI |
| engine/assets/ai/AiProfile.kt | AST |
| engine/assets/attribution/AttributionLedger.kt | AST |
| engine/physics3d/ragdoll/RagdollProfile.kt | PHY |
| engine/ui/GameSettings.kt | GUI |

The five gameplay definition sets also repeat one codec shape: `fun encode() = JSON.encodeToString(serializer(), this)`
plus `companion { private val JSON; fun decode(text) = JSON.decodeFromString(serializer(), text) }`.
**Helper:** use `engineJson` directly. A generic `DefinitionCodec<T>(serializer)` is optional; five 2-line copies do
not justify a new type.

### 1.3 Other configs with a shared equivalent

| Config | Files (owner) | Shared equivalent |
|---|---|---|
| `Json { prettyPrint = true }` | templates/AiKit.kt `PRETTY` (SMP), editor/ui/windows/assets/ConfigFileInspector.kt `PRETTY` (EDT), editor/operations/PlayAutomation.kt `pretty` (CLI), engine/utils/AssetsPacker.kt `projectJson` (AST) | new `prettyJson` in EngineJson.kt (**exact**) |
| `Json { prettyPrint = false }` / `{ prettyPrint = false; ignoreUnknownKeys = false }` / `{ ignoreUnknownKeys = false }` (all equal the default `Json`) | engine/assets/pack/PackedGuids.kt, PackedGameModule.kt (AST); engine/scripting/host/PrecompiledScripts.kt (SCR); editor/imgui/theme/EditorTheme.kt (EDT); editor/operations/OpTargets.kt (CLI) | the `Json` companion (**exact**) |
| `Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }` | engine/net/online/OnlineServiceClient.kt `serviceJson`, ServiceJoinCodeResolver.kt `json` (NET) | one `serviceJson` in engine/net/online (**exact**). `services/online/api/CallSupport.kt` is a separate build with a different config: leave it as is |

Keep as they are (unique settings): `SkAnimFormat`, `SurfaceAsset`, `FractureFormat` (serializers module),
`Serializer` (component module), `OnlineIdentity`, `EditorCameraMemory`, `AiKitReferences.nestedJson`,
`EmbeddedPack`, `WeaponSystem.JSON` (equal to `EmbeddedPack`'s; two uses don't justify a shared instance).

### 1.4 Hand-written JsonObject accessors: 91 inline chains in 29 files, plus 4 private helper sets

`editor/assetstore/providers/ProviderJson.kt` already has the right helper set (`JsonObject.string/long/int/obj/array/
strings`, null on a missing or mistyped key), but it is `internal` to the asset store. Other files write the same thing
again:

- private helpers: `ScenarioTests.kt` `JsonObject.text` (EDT), `SkateMcp.kt` `optStr`/`str` (CLI),
  `GameAutomation.kt` local `primitive`/`string` (TLG; its strict "must be a string" errors are deliberate, so it keeps
  its own); `OpArgs` (CLI framework) is the operation-argument version and stays.
- inline chains (count): OsmData 13, OperationRunner 6, MediaPipeBackend 6, Landmarks 6, PlayAutomation 5,
  SkateMcp 4, ScenarioTests 4, NominatimSearch 4, ScenarioOps 4, ScenarioImages 4, PrefabService 4,
  ScriptDataComponent 4, ActionMap 3, ProviderJson 3, AiKitUpdate 2, AiFilesActionHandler 2, TileSources 2,
  PrefabStore 2, TypeScriptHost 2, and 1 each in McpDocs, LookOps, SimReadyProvider, MocapProcess,
  ProjectModuleHost, SchemaMigrations, MissingComponent, PackedGameModule, GltfReferences, AiProfile.

**Helper:** move ProviderJson's accessors to a public `engine/assets/serialization/JsonAccess.kt` (AST), adding
`float`, `double`, `bool` and `JsonElement?.textOrNull()`. ProviderJson keeps only `getOk`. The chains migrate where an
accessor reads clearly. A chain that throws on purpose (`jsonPrimitive.int` without `OrNull`) stays.

### 1.5 Duplicated JSON contract: play automation file (editor writes it, game reads it)

`editor/operations/PlayAutomation.kt` (`toJson`) and `engine/launcher/GameAutomation.kt` (`GameAutomationConfig.parse`)
are two copies of the same 11-field data class (clone run of 11 lines), plus both `ENV`/`VERSION` constants. Each file
has one half of the format, so a field added to one side and not the other is caught only at run time.
**Helper:** `GameAutomationConfig.toJson()` in `engine-desktop` (TLG), the inverse of `parse`, with a round-trip test.
The editor builds a `GameAutomationConfig` and deletes `PlayAutomation`'s fields, `toJson` and constants (CLI). The
editor can already import `engine.launcher` (`api(project(":engine-desktop"))`; `GameView` is imported today).

### 1.6 Not duplicates (checked)

- `ScriptDataComponent.toJson/fromJson` vs `ScriptSaveData.SaveDataCodec`: different on-disk formats (untagged
  inspector values vs type-tagged save data). Merging them would change persisted data. Leave both.
- `readText` + `decodeFromString` (4 sites) and `writeText(encodeToString)` (7 sites): each one-liner has its own error
  policy. A helper would not shorten them.

## 2. Other clones (secondary, from the detector)

| Clone | Lines | Owner | Proposal |
|---|---|---|---|
| editor/operations/PlaySceneRestart.kt ≈ engine/launcher/GameSceneRestart.kt | whole class (diff: `close()` + handler fields) | TLG + CLI | `GameSceneRestart` implements `AutoCloseable` (keeps its handlers, unsubscribes, clears snapshots); `ScenePlayer` uses it and `PlaySceneRestart` is deleted |
| editor/operations/{Currency,Quest,Shop,Weapon}Ops.kt `define` | 9-line run ×4 (+ `replaceX` ×4) | GPL (area ops) | one `definitionSetOperation(name, doc, serializer, replace)` in a new GPL area file `editor/operations/DefinitionSetOps.kt` |
| engine/physics3d/IPhysics3D.kt ≈ ScenePhysicsQueries.kt | 16 (query signatures) | PHY | `IPhysics3D : ScenePhysicsQueries`, drop the re-declared signatures |
| engine/assets/Assets.kt `Models`/`Textures` ≈ engine/assets/defaults/EngineDefaults.kt | 24 + 19 | AST | the legacy `assets/...` constants (30 uses) move to `EngineDefaults` (`engine:` references); verify against the engine-defaults design first, since the strings differ |
| engine/assets/foliage/FoliageAssets.kt ≈ engine/assets/loading/GuidAssetCache.kt | 10 (versioned cache: `version`/`invalidate`/`clear`) | AST | shared `VersionedCache<K, V>` in engine/assets/loading |
| engine/ui/ContainerScreen.kt ≈ InventoryScreen.kt ≈ PauseMenu.kt | 12–13 (modal dim + vertical panel) | GUI | `UiModal.panel(name, sortOrder, padding)` builder |
| engine/ui/AchievementToast.kt ≈ QuestUi.kt | 11 (`update`: queue → show/hide overlay) | GUI | shared `ToastOverlay` driving a queue |
| engine/render/renderer/SplashRenderer.kt ≈ passes/PostProcessPass.kt | 12 (full-screen quad mesh data) | REN | one `FullscreenQuad` mesh factory |
| engine/export/android/AabAssembler.kt ≈ ApkAssembler.kt | 9 (zip copy and patch loop) | AND | shared `rewriteZip(template, out, replace)` in `ExportZip` |
| editor/ui/windows/animation/AnimationCurveEditor.kt ≈ AnimationIkCurveEditor.kt | 12 (plot layout) | EDT | shared curve-plot frame layout |
| engine/audio/Mixer.kt `AudioConfig` ≈ engine/settings/AudioSettings.kt | 15 fields | AUD + ECS | hypothesis only: `AudioSettings` is `@Serializable` (persisted) and `AudioConfig` says it is decoupled on purpose; verify against the audio settings design before merging |

Leave as they are: GL vs GLES RHI files (`GlVertexInput`/`GlesVertexLayout`, `GlRenderTarget`/`GlesRenderTarget`,
`GlCommandList`/`GlesCommandList`): separate backends by design. `JoinCodes.normalize` vs
`services/online/.../JoinCodeRegistry`: the service is its own build. `JoltPhysics3D` vs `SimplePhysics3D`
(8 lines): backend parallel code. `DefaultDockLayout`, `VehiclePresets`, `Window`, `JomlSerializers`, `RenderConsts2D`:
repeats inside one file, mostly tables.

## 3. Slices, one per owner (for the lead to file)

AST-1 comes first: every other JSON slice uses its helpers. TLG-1 comes before the CLI part that uses it.

| Slice | Owner | Files | Helper / change | Prio |
|---|---|---|---|---|
| AST-1 shared JSON helpers | AST | engine/assets/serialization/EngineJson.kt, new JsonAccess.kt; own users: GltfReferences, AiProfile, AttributionLedger, AssetsPacker, PackedGuids, PackedGameModule, PrefabStore, SchemaMigrations, MissingComponent | add `lenientJson`, `prettyJson`, public `JsonObject` accessors (from ProviderJson); migrate own files (§1.1–1.4) | P2 |
| GPL-1 definition sets | GPL | Achievement/Currency/Quest/WeaponDefinition.kt, ShopService.kt, CharacterConfigs.kt, DamageTypes.kt; editor/operations Currency/Quest/Shop/WeaponOps.kt, new DefinitionSetOps.kt | `engineJson` instead of 6 private copies; `lenientJson` instead of 4 `setJson`; one `definitionSetOperation` for the 4 `define` ops (§1.2, §2) | P2 |
| EDT-1 editor JSON | EDT | MocapProcess, MediaPipeBackend, BlenderImporter, OsmData, TileSources, UsdConverter, ProviderJson, NominatimSearch, ConfigFileInspector, EditorTheme, ScenarioTests, AiFilesActionHandler, SimReadyProvider | `lenientJson`/`prettyJson`/`Json`; accessors from JsonAccess; ProviderJson keeps only `getOk` (§1.1, 1.3, 1.4) | P2 |
| TLG-1 launcher contracts | TLG | engine/launcher/GameAutomation.kt, GameSceneRestart.kt | `GameAutomationConfig.toJson()` with a round-trip test; `GameSceneRestart : AutoCloseable` (§1.5, §2) | P2 |
| CLI-1 CLI/MCP and play ops | CLI | mcp/SkateMcp.kt, McpDocs.kt, cli/OperationRunner.kt, editor/operations/PlayAutomation.kt, PlaySceneRestart.kt, ScenePlayer.kt, OpTargets.kt, ScenarioOps.kt, ScenarioImages.kt, LookOps.kt | `lenientJson`, accessors; editor writes `GameAutomationConfig` and drops its copy; `ScenePlayer` uses `GameSceneRestart` and `PlaySceneRestart` is deleted (after TLG-1) | P2 |
| ANI-1 | ANI | AnimationControllerAsset.kt, mocap/Landmarks.kt | `engineJson`; `lenientJson` + accessors | P3 |
| NET-1 | NET | engine/net/online/OnlineServiceClient.kt, ServiceJoinCodeResolver.kt | one `serviceJson` for both | P3 |
| PHY-1 | PHY | ragdoll/RagdollProfile.kt, ecs/systems/DestructionSystem.kt, IPhysics3D.kt | `engineJson`; `lenientJson` (exact, saves unchanged); `IPhysics3D : ScenePhysicsQueries` | P3 |
| GUI-1 | GUI | GameSettings.kt; ContainerScreen, InventoryScreen, PauseMenu; AchievementToast, QuestUi | `engineJson`; `UiModal.panel` builder; shared toast overlay | P3 |
| SMP-1 | SMP | templates/AiKit.kt, AiKitUpdate.kt, WeaponSamples.kt | `prettyJson`; accessors; `engineJson` instead of `CharacterConfigs.json` | P3 |
| SCR-1 | SCR | scripting/host/PrecompiledScripts.kt, TypeScriptHost.kt, modules/ProjectModuleHost.kt | `Json`; accessors | P3 |
| ECS-1 | ECS | ecs/prefab/PrefabService.kt, ecs/components/ScriptDataComponent.kt | accessors only (not the codec, §1.6) | P3 |
| INP-1 | INP | input/ActionMap.kt | accessors | P3 |
| AST-2 | AST | Assets.kt, defaults/EngineDefaults.kt, foliage/FoliageAssets.kt, loading/GuidAssetCache.kt | legacy model/texture constants → `EngineDefaults` (verify against the design first); `VersionedCache` | P3 |
| REN-1 | REN | SplashRenderer.kt, passes/PostProcessPass.kt | `FullscreenQuad` | P3 |
| AND-1 | AND | export/android/AabAssembler.kt, ApkAssembler.kt | `ExportZip.rewriteZip` | P3 |

ECS-1, INP-1, SCR-1 and the 1-line parts of other slices are small. They can go into the owner's next task instead
of being filed on their own. The AUD/ECS `AudioConfig` vs `AudioSettings` item (§2) needs a design check before any
slice. Ownership to confirm: DestructionSystem (PHY or ECS), the area ops for Currency/Quest/Shop/Weapon (GPL, by
the "area operation files belong to the area owner" rule), and the play ops (CLI).
