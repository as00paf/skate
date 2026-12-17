# Cleanup report: dead code and duplicate code (QA-50)

Goal (docs/plans/owner-goals-2026-12-14.txt): reduce the codebase by thousands of lines and keep every feature. This
report lists the candidates. It deletes nothing: the lead files owner tasks from it.

Snapshot: `agents/qa` at `1ae43cddf` (master `05751bf83` merged). The ProGuard pass read the compiled classes of the
five JVM modules from the 2026-12-15 13:30 builds. Code size: 187 000 main lines (1 748 files), 163 000 test lines.

Files:
- `docs/audit/cleanup-candidates.tsv`: every candidate (946 rows): owner, confidence, lines, file:line, kind, name,
  reason, tools that found it.
- `tools/scripts/cleanup_report.sh` and `tools/scripts/cleanup_report_*.py`: the scripts. They reproduce every number
  below (see [Reproduce](#reproduce)).

## Bottom line

There is not much pure dead code: 619 declarations, about 5 070 lines. Only 417 of those lines are high
confidence, and 1 133 are planned features that nothing wires yet. Most of the possible saving is in duplication and
repeated boilerplate: test fixtures, one-value editor commands, parallel backends. Those need refactoring, not deletion. A realistic total for high- and medium-confidence work is 7 000 to
9 000 lines (the estimates overlap a little; see each item).

| Category | Found | Lines | Confidence |
|---|---|---:|---|
| Quarantined tests (`src/test-quarantine/`, in no source set) | 10 files | 2 118 | high (never compiled or run) |
| Duplicated test code (CPD, ≥ 60 tokens) | 579 clone groups | 4 100 distinct duplicated lines | medium (shared fixtures) |
| Dead production code: two tools agree, or one tool and a name used nowhere else | 93 declarations | 417 | high |
| Unreachable production code, ProGuard only | 270 declarations | 1 888 | medium |
| Production code used only by tests | 145 declarations | 821 | medium (delete with its tests, or wire it) |
| Planned features not wired yet (NET, TLG-93 `Code/` modules, EDT-60 GitHub sign-in, signature help) | 57 declarations | 1 133 | low (wire or remove: a decision) |
| Other dead-code candidates with a caveat (Android-only, script name, vendored FastNoiseLite, `glcommon`) | 54 declarations | 810 | low |
| Duplicated main code (CPD, ≥ 50 tokens) | 216 clone groups | 1 663 distinct duplicated lines | medium |
| One-value "set and undo" editor commands | 55 classes | 1 426 | medium (~900 removable) |
| detekt: unused imports | 268 | 268 | high |
| detekt: unused private members, parameters, unreachable code | 59 | ~70 | high |

## Biggest wins first

| # | Owner | Candidate | Est. saving | Confidence | Why |
|---:|---|---|---:|---|---|
| 1 | QA | `src/test-quarantine/` (10 files: `GridLinesTest` 516, `ProjectActionHandlerTest` 335, `SceneActionHandlerTest` 302, `RenderPipelineTest` 262, …) | 2 118 | high | Not in any source set since QA-07 (docs/bugs.md "Quarantined tests"). They test APIs that no longer exist. Rewrite the few behaviours that still lack tests, then delete the folder. |
| 2 | QA | Shared test fixtures for the most-copied setup blocks: showcase and template load-and-play (one block copied 16 times in `game/samples/*Test`, `templates/*Test`, `FollowCameraSystemTest`), the ImGui render-test harness (`editor/ui/windows/animation/*RenderTest`, `UnsavedAssetsModalRenderTest`, `SceneHierarchyRuntimeOnlyTest`), the physics and locomotion rig (`GroundProbeSystemTest`, `MountAndRespawnSystemsTest`, `MountPoseTest`, `SkateWaterBailTest`, `SwimSystemTest`, `FootIkSystemTest`), and the Vulkan parity views (`ShowcaseParityViews` and `FeatureShowcaseVulkanParityGpuTest`) | 1 500 – 2 500 | medium | CPD finds 4 100 distinct duplicated lines in tests. Top folders: `engine/ecs/systems` 351, `game/samples` 340, `engine/render/rhi/vulkan` 289, `editor/imgui/components` 274, `game/player` 221, `editor/ui/windows/animation` 201. |
| 3 | EDT (+CLI for operations) | 55 one-value commands (≤ 40 lines, `execute` sets a value, `undo` restores it), e.g. `SetProjectLodCommand`, `SetProjectShadowQualityCommand`, `SetProjectTextureQualityCommand`, `SetGraphicsBackendCommand`, `SetPauseMenuEntryShownCommand` in `editor/commands/project/` | ~900 of 1 426 | medium | `editor/commands/environment/EnvironmentPropertyCommand<T>(displayNameKey, targetName, setter, oldValue, newValue)` already does this generically. Generalise it, then replace each class with a call. Check each class first: some add `isNoOp` or a side effect after the set (`applyToEngine()`). |
| 4 | all | Unreachable production code (ProGuard, high and medium; per-owner tables below) | up to 2 300 | high 417, medium 1 888 | Most rows are small methods. The largest are listed in each owner's table. |
| 5 | all | Production code used only by tests (per-owner tables) | up to 821 | medium | Delete it with its tests, or wire it if it is an unfinished feature. Unfinished features are marked in item 6 and in the tables. |
| 6 | NET | Multiplayer and Steam code that nothing wires yet: `LobbySession` 100, `UdpTransport` 46, `PeerTransport` 26, `NetServerSystem` and `NetClientSystem` 31, `DestructionReplication*` ~150, `FracturedMessage` 69, `SteamCmdInstaller`, `SteamCmdManager`, `AppBuildScript`, `SteamCmdLocator`, `JdkSteamCmd*` ~230 | ~710 | low (features) | Each of these is a documented feature (NET-01, NET-02, NET-05, NET-07, NET-15) waiting for game or editor wiring (e.g. docs/testing/NET-02.md: "needs game wiring … registering `NetServerSystem`/`NetClientSystem`"). Under "keep every feature" these are wiring tasks, not deletions. The lead decides. |
| 7 | REN | Dead 3D batch path: `render/data/RenderBatch3D.kt` (188) and `render/renderer/TextureRenderer3D.kt` (60) reference only each other. `RenderBatch2D` repeats 140 lines of `RenderBatch3D` (CPD) | 248 | medium | Name matching misses this pair because each one names the other; ProGuard reports both unreachable. Deleting the pair also removes the `RenderBatch2D` clone. |
| 8 | TLG + REN | `SplashRenderer` (65) is built in `RenderResourcesFactory`, but `RenderResources.splash` is never read. `SkyboxRenderer` (81, plus a cube VAO and the skybox shader loaded at startup) is the same: `RenderResources.skybox` is never read | ~150 | medium | Splash: this is a bug, not only dead code. Projects set a splash image and the exporter packs it, but no game draws it. Recorded as **BUG-033** (wire it per AST-15 §5, or remove the setting and the renderer together). Skybox: confirm with REN that the sky pass replaced it. |
| 9 | AST | `AssetsManager.loadTextureResult`, `loadModelResult`, `loadSoundResult`, `unloadAll` (used only by tests); `loadShaderResult`, `unloadModel`, `unloadSound`, `unloadAnimation`, `hasSound`, `hasAnimation`, `getAnimations`, `getShaders`, `reloadShaders` (unused) | ~60 | high/medium | Leftovers of an earlier `AssetsManager` API. |
| 10 | unmapped (lead) | `engine/EngineExtensions.kt:85` `GameObject.getComponent(type: ComponentType)`: an 86-line `when` | 86 | medium | ProGuard: unreachable. Grep finds no call that passes a `ComponentType`. |
| 11 | unmapped (lead) | `engine/procedural/noise/FastNoiseLite.kt`: noise types the engine never uses (OpenSimplex2/2S, cellular, value, perlin, domain-warp variants, fractal modes) | ~600 | low | Vendored MIT port (Jordan Peck). Trimming it makes upstream fixes harder to merge. Remove only if the lead accepts that. |
| 12 | AND + REN | Shared logic of the desktop GL backend (`engine-desktop/.../rhi/opengl`, 1 216 lines) and the GLES backend (`engine-runtime/.../rhi/gles`, 2 169 lines). Normalised line matching finds ~300 lines in common across 12 file pairs (`GlCommandList`/`GlesCommandList` 68, `GlRenderTarget`/`GlesRenderTarget` 50, `GlShader`/`GlesShader` 40, `GlTexture`/`GlesTexture` 39) | ~250 | low (design) | `rhi/glcommon/` already exists. Moving more into it, behind a small GL function table, is a design decision for AND and REN. |
| 13 | EDT | `Save*Command` family in `editor/commands/project/`: `SaveConfigFileCommand`, `SaveScriptCommand`, `SaveMaterialFileCommand`, `Save{Font,Sound,Model,Texture}ImportSettingsCommand` (7 files, 333 lines). Each one reads the old text, writes the new text, undoes by restoring or deleting, and reports failure | ~180 | medium | CPD: `SaveConfigFileCommand` and `SaveScriptCommand` share 29 lines; the font and sound import-settings commands share 14. One "write text file with undo" command covers all seven. |
| 14 | EDT | File inspectors and import panels (`editor/ui/windows/assets/*FileInspector.kt`, `*ImportPanel.kt`, 1 914 lines): repeated header, save and revert rows (CPD: `ItemFileInspector` and `DamageTypeFileInspector` share 12 + 12 lines, `AiProfile`, `Fracture` and `Material` share 7 × 3, model and texture panels 12) | ~150 | medium | Extract the shared row helpers. |
| 15 | all | Unused imports: 135 in main code, 133 in tests | 268 | high | Mechanical. The detekt baselines hold them today, so `build.sh lint` stays quiet about them. Owners fix theirs, then QA re-baselines (`build.sh lint --baseline`). |

## Method

Four detectors, all run offline from jars or Python scripts (never Gradle):

1. **detekt-cli 1.23.8** (the version the build uses), default rules plus `UnusedPrivateMember`, `UnusedPrivateClass`,
   `UnusedPrivateProperty`, `UnusedParameter`, `UnusedImports`, `UnreachableCode`, with **no baseline**. The build's
   baselines hide the old findings. These checks only see inside one file.
2. **PMD CPD 7.9.0** for Kotlin: main code at 50 tokens, main code at 75 tokens with identifiers and literals ignored
   (finds structural clones), and tests at 60 tokens. "Removable" = lines × (copies − 1). "Distinct" counts each
   duplicated line once.
3. **Name cross-reference scan** (`cleanup_report_names.py`). It flags a non-private, non-override declaration whose name appears
   nowhere else in main code, tests, scripts (`.kts`), resources (JSON, scenes, prefabs, shaders) or
   `META-INF/services`. "Test-only" means only tests use the name. It walks chains: code whose only uses are inside
   dead code. A name shared with any other symbol counts as a use, so this scan is conservative: it never flags a
   common name.
4. **ProGuard 7.6.1 `-printusage`**: whole-program reachability over the compiled classes of `:` (editor),
   `:engine-runtime`, `:engine-desktop`, `:tools:cli` and `:tools:mcp`. Roots: every `main`, every ServiceLoader
   implementation, `GameModule` implementations, component fields (the inspector reads them by reflection) and
   kotlinx serializers. This finds dead members with common names, and groups of classes that only reference each
   other. `cleanup_report_proguard_usage.py` drops what the compiler generates (data-class `copy`/`componentN`, synthetic members, accessors,
   lambdas, `WhenMappings`), `inline` and `override` functions, file facades, and objects that hold only `const val`
   (inlined at call sites).

`cleanup_report_merge.py` joins the four by file:line and assigns owners from the GameEngine.md ownership map.
Paths outside the map show as `LEAD?`. Confidence:
- **high**: a detekt finding, or the name scan and ProGuard agree (or ProGuard plus a name used nowhere else).
- **medium**: one tool only (usually ProGuard on a common name), or used only by tests.
- **low**: a caveat applies. The class is used in `android/` (that module is not compiled here), a distinctive name
  appears in scripts or resources, the code is in vendored FastNoiseLite, or it is in `rhi/glcommon` (shared with
  GLES).

Spot checks (grep, by hand): `SplashRenderer`/`SkyboxRenderer` (fields never read), `RenderBatch3D` and
`TextureRenderer3D` (only reference each other), `getComponent(ComponentType)` (no caller), `NetServerSystem` (no
reference; NET-02 says wiring is pending), and `ProjectCodeCompiler` (SCR-28 just landed it; later TLG-93 slices wire
it, so it is low priority to touch and must not be deleted).

### Caveats

- **Public engine API and user code.** TLG-93 `Code/` modules and `.kts` scripts compile against the engine at run
  time. Kotlin scripts can call any public class, not only the `ctx.*` script facade. A public engine-runtime member
  that nothing in the repo uses may still be used by a user project. Before you delete public API from
  `engine-runtime`, check `docs/scripting-api.md` and the `ApiIndex`.
- **Android.** `android/` is not built in this environment. ProGuard rows under `rhi/gles/` are dropped, and rows for
  classes used in `android/` are marked low. `EglProbe` and `MobileQualityTier` are examples.
- **Unfinished features.** "Test-only" and "unreachable" include features whose wiring is still a planned task (NET,
  `ProjectCodeCompiler`, `GitHubDeviceFlow` from EDT-60, `SignatureHelp` in docs/scripting-completion.md). The owner
  checks the task and design note before deleting anything.
- **Line counts** come from brace matching on the source. They are close but not exact for expression bodies.
  Interface members count only their declaration line; implementations are overrides and are not listed.
- **Not covered:** unused resources (textures, shaders, strings), unused Gradle dependencies, and dead branches inside
  live functions.

## Candidates by owner

Sorted by total lines. Each table lists up to 15 declarations, the low-confidence rows last. The rest are in
`docs/audit/cleanup-candidates.tsv`. Paths are shortened: `…` stands for `kotlin/com/pafoid/skate`.

### REN

Dead-code candidates: 102 declarations, 934 lines (high 6, medium 840, low 88); detekt: 3 unused imports, 6 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 17 groups, ~272 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 188 | medium | `engine-runtime/src/main/…/engine/render/data/RenderBatch3D.kt:20` class `RenderBatch3D` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 60 | medium | `engine-runtime/src/main/…/engine/render/renderer/TextureRenderer3D.kt:10` class `TextureRenderer3D` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 38 | medium | `engine-runtime/src/main/…/engine/render/rhi/BlockCompression.kt:130` fun `decode` | unreachable from entry points (ProGuard) though named in 108 other main file(s): referenced only from dead code or stored and never read |
| 37 | medium | `engine-runtime/src/main/…/engine/render/texture/SpriteAtlas.kt:11` class `SpriteAtlas` | used only by 1 test file(s): delete with its tests, or wire it |
| 33 | medium | `engine-runtime/src/main/…/engine/render/texture/Billboard.kt:12` class `Billboard` | used only by 1 test file(s): delete with its tests, or wire it |
| 26 | medium | `engine-runtime/src/main/…/engine/render/capture/CapturedFrame.kt:4` class `CapturedFrame` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 24 | medium | `engine-runtime/src/main/…/engine/render/ui/GridFont.kt:6` class `GridFont` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 19 | medium | `engine-runtime/src/main/…/engine/render/renderer/passes/PostProcessSettings.kt:81` fun `reset` | unreachable from entry points (ProGuard) though named in 115 other main file(s): referenced only from dead code or stored and never read |
| 18 | medium | `engine-runtime/src/main/…/engine/render/renderer/passes/FxaaEdge.kt:8` class `FxaaEdge` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 17 | medium | `engine-runtime/src/main/…/engine/render/renderer/SplashRenderer.kt:38` fun `render` | unreachable from entry points (ProGuard) though named in 443 other main file(s): referenced only from dead code or stored and never read |
| 15 | medium | `engine-runtime/src/main/…/engine/render/renderer/Renderer.kt:95` fun `readFrame` | used only by 1 test file(s): delete with its tests, or wire it |
| 14 | medium | `engine-runtime/src/main/…/engine/render/post/PostProcessProfile.kt:129` fun `from` | unreachable from entry points (ProGuard) though named in 176 other main file(s): referenced only from dead code or stored and never read |
| 13 | medium | `engine-runtime/src/main/…/engine/render/cache/GpuResourceCache.kt:27` fun `acquire` | unreachable from entry points (ProGuard) though named in 8 other main file(s): referenced only from dead code or stored and never read |
| 13 | medium | `engine-runtime/src/main/…/engine/render/renderer/SkyboxRenderer.kt:19` fun `render` | unreachable from entry points (ProGuard) though named in 443 other main file(s): referenced only from dead code or stored and never read |
| 10 | medium | `engine-runtime/src/main/…/engine/render/cache/GpuResourceCache.kt:46` fun `release` | unreachable from entry points (ProGuard) though named in 40 other main file(s): referenced only from dead code or stored and never read |
| … | | 87 more in `docs/audit/cleanup-candidates.tsv` | |

detekt intra-file findings (high confidence, mostly 1 line each): `engine-runtime/src/main/…/engine/render/ColorTarget.kt:15` UnusedPrivateProperty `msaaSamples`, `engine-runtime/src/main/…/engine/render/renderer/PickingRenderer.kt:38` UnusedPrivateProperty `logger`, `engine-runtime/src/main/…/engine/render/renderer/ShadowRenderer.kt:209` UnusedPrivateProperty `POLYGON_OFFSET_FACTOR`, `engine-runtime/src/main/…/engine/render/renderer/ShadowRenderer.kt:210` UnusedPrivateProperty `POLYGON_OFFSET_UNITS`, `engine-runtime/src/main/…/engine/render/renderer/passes/TerrainPass.kt:99` UnusedParameter `scene`, `engine-runtime/src/main/…/engine/render/water/OceanRenderer.kt:62` UnusedPrivateProperty `vec3`.

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 66 | 66 lines × 2 | `engine-runtime/src/main/…/engine/render/data/RenderBatch2D.kt:52`; `engine-runtime/src/main/…/engine/render/data/RenderBatch3D.kt:51` |
| 53 | 53 lines × 2 | `engine-runtime/src/main/…/engine/render/data/RenderBatch2D.kt:142`; `engine-runtime/src/main/…/engine/render/data/RenderBatch3D.kt:143` |
| 19 | 19 lines × 2 | `engine-runtime/src/main/…/engine/render/data/RenderBatch2D.kt:26`; `engine-runtime/src/main/…/engine/render/data/RenderBatch3D.kt:25` |
| 17 | 17 lines × 2 | `engine-runtime/src/main/…/engine/render/renderer/SplashRenderer.kt:19`; `engine-runtime/src/main/…/engine/render/renderer/passes/PostProcessPass.kt:187` |
| 16 | 16 lines × 2 | `engine-runtime/src/main/…/engine/render/data/RenderBatch2D.kt:199`; `engine-runtime/src/main/…/engine/render/data/RenderBatch3D.kt:192` |
| 16 | 16 lines × 2 | `engine-runtime/src/main/…/engine/render/renderer/Renderer2D.kt:47`; `engine-runtime/src/main/…/engine/render/renderer/TextureRenderer3D.kt:37` |

### LEAD? (paths outside the ownership map: `engine/utils`, `engine/procedural`, `engine/terrain`, `engine/gameplay`, `engine/core`, `engine/settings`, `engine/environment`, …; the lead assigns)

Dead-code candidates: 93 declarations, 1107 lines (high 66, medium 429, low 612); detekt: 4 unused imports, 0 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 7 groups, ~66 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 86 | medium | `engine-runtime/src/main/…/engine/EngineExtensions.kt:85` fun `getComponent` | unreachable from entry points (ProGuard) though named in 201 other main file(s): referenced only from dead code or stored and never read |
| 60 | medium | `engine-runtime/src/main/…/engine/utils/NoiseGenerator.kt:9` class `NoiseGenerator` | used only by 2 test file(s): delete with its tests, or wire it |
| 34 | medium | `engine-runtime/src/main/…/engine/gameplay/traversal/TraversalSensor.kt:221` object `TraversalDebugDraw` | used only by 1 test file(s): delete with its tests, or wire it |
| 27 | medium | `engine-runtime/src/main/…/engine/utils/Interpolator.kt:69` fun `cubicSpline` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 21 | medium | `engine-runtime/src/main/…/engine/utils/Interpolator.kt:47` fun `cubicSpline` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 12 | high | `engine-runtime/src/main/…/engine/utils/ShaderConst.kt:11` class `Attribs` | class (detekt, intra-file) |
| 12 | medium | `engine-runtime/src/main/…/engine/environment/WaterWaves.kt:77` fun `displace` | used only by 1 test file(s): delete with its tests, or wire it |
| 11 | medium | `engine-runtime/src/main/…/engine/environment/WaterWaves.kt:104` fun `jacobian` | used only by 1 test file(s): delete with its tests, or wire it |
| 11 | medium | `engine-runtime/src/main/…/engine/gameplay/items/Inventory.kt:99` fun `wear` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 11 | medium | `engine-runtime/src/main/…/engine/terrain/BiomeMap.kt:114` fun `topFour` | used only by 1 test file(s): delete with its tests, or wire it |
| 9 | medium | `engine-runtime/src/main/…/engine/procedural/NoiseField.kt:55` fun `sample` | unreachable from entry points (ProGuard) though named in 53 other main file(s): referenced only from dead code or stored and never read |
| 9 | medium | `engine-runtime/src/main/…/engine/procedural/NoiseField.kt:69` fun `fill` | unreachable from entry points (ProGuard) though named in 44 other main file(s): referenced only from dead code or stored and never read |
| 9 | medium | `engine-runtime/src/main/…/engine/utils/UnitType.kt:13` fun `valueOf` | unreachable from entry points (ProGuard) though named in 11 other main file(s): referenced only from dead code or stored and never read |
| 8 | high | `engine-runtime/src/main/…/engine/EngineExtensions.kt:256` fun `associateWithNotNull` | name referenced nowhere else |
| 8 | high | `engine-runtime/src/main/…/engine/utils/Interpolator.kt:97` fun `lerpAngle` | no reference anywhere; unreachable from every entry point (ProGuard) |
| … | | 78 more in `docs/audit/cleanup-candidates.tsv` | |

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 20 | 20 lines × 2 | `engine-desktop/src/main/…/engine/core/Window.kt:168`; `engine-desktop/src/main/…/engine/core/Window.kt:199` |
| 16 | 8 lines × 3 | `engine-runtime/src/main/…/engine/utils/Interpolator.kt:26`; `engine-runtime/src/main/…/engine/utils/Interpolator.kt:53`; `engine-runtime/src/main/…/engine/utils/Interpolator.kt:75` |
| 14 | 14 lines × 2 | `engine-runtime/src/main/…/engine/utils/RenderConsts2D.kt:12`; `engine-runtime/src/main/…/engine/utils/RenderConsts2D.kt:32` |
| 5 | 5 lines × 2 | `engine-runtime/src/main/…/engine/terrain/HeightField.kt:32`; `engine-runtime/src/main/…/engine/terrain/surface/SurfaceQueries.kt:255` |
| 4 | 4 lines × 2 | `engine-runtime/src/main/…/engine/gameplay/traversal/Climb.kt:202`; `engine-runtime/src/main/…/engine/gameplay/traversal/Ledge.kt:197` |
| 4 | 4 lines × 2 | `engine-runtime/src/main/…/engine/terrain/surface/TrailStore.kt:91`; `engine-runtime/src/main/…/engine/terrain/surface/TrailStore.kt:99` |

### EDT

Dead-code candidates: 83 declarations, 499 lines (high 43, medium 338, low 118); detekt: 81 unused imports, 11 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 61 groups, ~558 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 28 | medium | `src/main/…/editor/help/HelpMarkdown.kt:242` fun `problems` | unreachable from entry points (ProGuard) though named in 21 other main file(s): referenced only from dead code or stored and never read |
| 26 | medium | `src/main/…/editor/imgui/MImGui.kt:311` fun `iconButton` | unreachable from entry points (ProGuard) though named in 5 other main file(s): referenced only from dead code or stored and never read |
| 25 | medium | `src/main/…/editor/imgui/data/ActionIcons.kt:3` object `ActionIcons` | used only by 1 test file(s): delete with its tests, or wire it |
| 21 | medium | `src/main/…/editor/imgui/MImGui.kt:347` fun `section` | unreachable from entry points (ProGuard) though named in 27 other main file(s): referenced only from dead code or stored and never read |
| 20 | medium | `src/main/…/editor/vcs/JGitVcsService.kt:529` class `JGitCloner` | used only by 1 test file(s): delete with its tests, or wire it |
| 16 | medium | `src/main/…/editor/commands/project/OpenSceneCommand.kt:7` class `OpenSceneCommand` | used only by 1 test file(s): delete with its tests, or wire it |
| 16 | medium | `src/main/…/editor/imgui/ImGuiExtensions.kt:14` fun `loadFonts` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 9 | high | `src/main/…/editor/gizmos/Gizmo.kt:29` fun `rayToLineDist` | no reference anywhere; unreachable from every entry point (ProGuard) |
| 9 | medium | `src/main/…/editor/imgui/components/FieldKinds.kt:55` fun `ofField` | used only by 2 test file(s): delete with its tests, or wire it |
| 8 | high | `src/main/…/editor/imgui/MImGui.kt:369` fun `toolbarGroup` | no reference anywhere; unreachable from every entry point (ProGuard) |
| 8 | medium | `src/main/…/editor/imgui/components/Component.kt:277` fun `indexOf` | unreachable from entry points (ProGuard) though named in 55 other main file(s): referenced only from dead code or stored and never read |
| 8 | medium | `src/main/…/editor/search/history/SearchHistory.kt:50` fun `clear` | unreachable from entry points (ProGuard) though named in 284 other main file(s): referenced only from dead code or stored and never read |
| 7 | medium | `src/main/…/editor/search/history/SearchHistory.kt:59` fun `remove` | unreachable from entry points (ProGuard) though named in 167 other main file(s): referenced only from dead code or stored and never read |
| 7 | medium | `src/main/…/editor/settings/DisplaySettings.kt:6` class `DisplaySettings` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 7 | medium | `src/main/…/editor/ui/windows/input/InputTestingModel.kt:84` fun `buttonChanges` | used only by 1 test file(s): delete with its tests, or wire it |
| … | | 68 more in `docs/audit/cleanup-candidates.tsv` | |

detekt intra-file findings (high confidence, mostly 1 line each): `src/main/…/editor/gizmos/SceneVisualsGizmo.kt:48` UnusedParameter `cameraPosition`, `src/main/…/editor/imgui/ImGuiLayer.kt:209` UnusedParameter `dt`, `src/main/…/editor/terrain/TerrainBrush.kt:291` UnusedPrivateProperty `_`, `src/main/…/editor/terrain/TrailOverlay.kt:54` UnusedPrivateProperty `_`, `src/main/…/editor/ui/handlers/EditorInputHandler.kt:33` UnusedPrivateProperty `clipboardService`, `src/main/…/editor/ui/windows/assetBrowser/TexturesTab.kt:21` UnusedPrivateProperty `undoRedoManager`, `src/main/…/editor/ui/windows/assetBrowser/TexturesTab.kt:98` UnusedPrivateProperty `renderComponent`, `src/main/…/editor/ui/windows/osm/CityImportModel.kt:91` UnusedParameter `width`, `src/main/…/editor/ui/windows/scene/PropertiesWindow.kt:169` UnusedParameter `go`, `src/main/…/editor/ui/windows/scene/SceneHierarchyWindow.kt:61` UnusedPrivateProperty `clipboardService`, `src/main/…/editor/ui/windows/scripting/ScriptEditorWindow.kt:102` UnusedPrivateProperty `requestAt`.

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 29 | 29 lines × 2 | `src/main/…/editor/commands/project/SaveConfigFileCommand.kt:7`; `src/main/…/editor/commands/project/SaveScriptCommand.kt:8` |
| 20 | 20 lines × 2 | `src/main/…/editor/gizmos/ColliderGizmo.kt:181`; `src/main/…/editor/gizmos/WheelGizmo.kt:170` |
| 20 | 10 lines × 3 | `src/main/…/editor/ui/windows/assets/AiProfileFileInspector.kt:65`; `src/main/…/editor/ui/windows/assets/DamageTypeFileInspector.kt:71`; `src/main/…/editor/ui/windows/assets/ItemFileInspector.kt:164` |
| 20 | 10 lines × 3 | `src/main/…/editor/commands/animation/CreateControllerCommand.kt:15`; `src/main/…/editor/commands/animation/SaveAnimationClipCommand.kt:25`; `src/main/…/editor/commands/animation/SaveControllerCommand.kt:19` |
| 14 | 14 lines × 2 | `src/main/…/editor/ui/windows/animation/AnimationCurveEditor.kt:58`; `src/main/…/editor/ui/windows/animation/AnimationIkCurveEditor.kt:136` |
| 14 | 14 lines × 2 | `src/main/…/editor/commands/project/SaveFontImportSettingsCommand.kt:39`; `src/main/…/editor/commands/project/SaveSoundImportSettingsCommand.kt:39` |

### NET

Dead-code candidates: 45 declarations, 712 lines (high 0, medium 0, low 712); detekt: 0 unused imports, 0 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 0 groups, ~0 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 100 | low | `engine-runtime/src/main/…/engine/net/LobbySession.kt:13` class `LobbySession` | used only by 1 test file(s): delete with its tests, or wire it; multiplayer feature awaiting game wiring (NET-01/02/05/15) |
| 69 | low | `engine-runtime/src/main/…/engine/net/DestructionReplication.kt:62` class `FracturedMessage` | used only by 1 test file(s): delete with its tests, or wire it; multiplayer feature awaiting game wiring (NET-01/02/05/15) |
| 57 | low | `engine-runtime/src/main/…/engine/platform/steampipe/SteamCmdInstaller.kt:56` class `SteamCmdInstaller` | used only by 1 test file(s): delete with its tests, or wire it; SteamPipe publishing awaiting editor wiring (NET-07) |
| 54 | low | `engine-runtime/src/main/…/engine/platform/steampipe/AppBuildScript.kt:13` class `AppBuildScript` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read; SteamPipe publishing awaiting editor wiring (NET-07) |
| 52 | low | `engine-runtime/src/main/…/engine/platform/steampipe/SteamCmdManager.kt:22` class `SteamCmdManager` | used only by 1 test file(s): delete with its tests, or wire it; SteamPipe publishing awaiting editor wiring (NET-07) |
| 46 | low | `engine-runtime/src/main/…/engine/net/UdpTransport.kt:22` class `UdpTransport` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read; multiplayer feature awaiting game wiring (NET-01/02/05/15) |
| 34 | low | `engine-runtime/src/main/…/engine/net/DestructionReplication.kt:138` class `DestructionReplicationServer` | used only by 1 test file(s): delete with its tests, or wire it; multiplayer feature awaiting game wiring (NET-01/02/05/15) |
| 34 | low | `engine-runtime/src/main/…/engine/net/DestructionReplication.kt:178` class `DestructionReplicationClient` | used only by 1 test file(s): delete with its tests, or wire it; multiplayer feature awaiting game wiring (NET-01/02/05/15) |
| 26 | low | `engine-runtime/src/main/…/engine/net/PeerTransport.kt:31` class `PeerTransport` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read; multiplayer feature awaiting game wiring (NET-01/02/05/15) |
| 25 | low | `engine-runtime/src/main/…/engine/platform/steampipe/SteamCmdInstaller.kt:18` class `JdkSteamCmdDownloader` | unreachable (ProGuard) and its name is used nowhere else; SteamPipe publishing awaiting editor wiring (NET-07) |
| 20 | low | `engine-runtime/src/main/…/engine/platform/steampipe/SteamCmd.kt:26` class `JdkSteamCmdRunner` | unreachable (ProGuard) and its name is used nowhere else; SteamPipe publishing awaiting editor wiring (NET-07) |
| 18 | low | `engine-runtime/src/main/…/engine/net/NetSystems.kt:15` class `NetServerSystem` | no reference anywhere; unreachable from every entry point (ProGuard); multiplayer feature awaiting game wiring (NET-01/02/05/15) |
| 18 | low | `engine-runtime/src/main/…/engine/platform/steampipe/SteamCmdLocator.kt:14` class `SteamCmdLocator` | used only by 1 test file(s): delete with its tests, or wire it; SteamPipe publishing awaiting editor wiring (NET-07) |
| 16 | low | `engine-runtime/src/main/…/engine/net/DestructionReplication.kt:39` object `DestructibleReplicator` | used only by 1 test file(s): delete with its tests, or wire it; multiplayer feature awaiting game wiring (NET-01/02/05/15) |
| 16 | low | `engine-runtime/src/main/…/engine/net/LagCompensation.kt:25` fun `stateAt` | used only by 1 test file(s): delete with its tests, or wire it; multiplayer feature awaiting game wiring (NET-01/02/05/15) |
| … | | 30 more in `docs/audit/cleanup-candidates.tsv` | |

### AST

Dead-code candidates: 86 declarations, 357 lines (high 103, medium 226, low 28); detekt: 8 unused imports, 0 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 15 groups, ~123 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 44 | high | `engine-runtime/src/main/…/engine/assets/data/SpriteSheet.kt:5` class `SpriteSheet` | unreachable (ProGuard) and its name is used nowhere else |
| 43 | medium | `engine-runtime/src/main/…/engine/assets/data/CubeMap.kt:17` class `CubeMap` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 23 | high | `engine-runtime/src/main/…/engine/assets/loaders/AssimpExtensions.kt:17` fun `printMetadata` | no reference anywhere; unreachable from every entry point (ProGuard) |
| 20 | medium | `engine-runtime/src/main/…/engine/assets/loading/AssetLoadService.kt:92` fun `release` | unreachable from entry points (ProGuard) though named in 40 other main file(s): referenced only from dead code or stored and never read |
| 16 | medium | `engine-runtime/src/main/…/engine/assets/loading/AssetResult.kt:4` class `AssetResult` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 12 | medium | `engine-runtime/src/main/…/engine/assets/foliage/FoliageMasks.kt:69` fun `write` | unreachable from entry points (ProGuard) though named in 88 other main file(s): referenced only from dead code or stored and never read |
| 12 | medium | `engine-runtime/src/main/…/engine/assets/prefab/PrefabStore.kt:34` fun `loadAll` | unreachable from entry points (ProGuard) though named in 3 other main file(s): referenced only from dead code or stored and never read |
| 10 | medium | `engine-runtime/src/main/…/engine/assets/AssetsManager.kt:635` fun `loadModel` | unreachable from entry points (ProGuard) though named in 15 other main file(s): referenced only from dead code or stored and never read |
| 6 | medium | `engine-runtime/src/main/…/engine/assets/AssetsManager.kt:494` fun `loadTextureResult` | used only by 3 test file(s): delete with its tests, or wire it |
| 6 | medium | `engine-runtime/src/main/…/engine/assets/AssetsManager.kt:507` fun `loadModelResult` | used only by 1 test file(s): delete with its tests, or wire it |
| 6 | medium | `engine-runtime/src/main/…/engine/assets/AssetsManager.kt:528` fun `loadSoundResult` | used only by 1 test file(s): delete with its tests, or wire it |
| 6 | medium | `engine-runtime/src/main/…/engine/assets/procedural/MeshBuilder.kt:33` fun `bounds` | unreachable from entry points (ProGuard) though named in 13 other main file(s): referenced only from dead code or stored and never read |
| 6 | medium | `engine-runtime/src/main/…/engine/utils/AssetsPacker.kt:102` fun `selectFiles` | used only by 5 test file(s): delete with its tests, or wire it |
| 5 | high | `engine-runtime/src/main/…/engine/assets/Assets.kt:77` object `Folders` | name referenced nowhere else |
| 5 | medium | `engine-runtime/src/main/…/engine/assets/AssetsManager.kt:543` fun `unloadAll` | used only by 1 test file(s): delete with its tests, or wire it |
| … | | 71 more in `docs/audit/cleanup-candidates.tsv` | |

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 19 | 19 lines × 2 | `engine-runtime/src/main/…/engine/assets/foliage/FoliageAssets.kt:27`; `engine-runtime/src/main/…/engine/assets/loading/GuidAssetCache.kt:23` |
| 18 | 9 lines × 3 | `engine-runtime/src/main/…/engine/assets/cooked/CookedFontFormat.kt:43`; `engine-runtime/src/main/…/engine/assets/cooked/CookedModelFormat.kt:53`; `engine-runtime/src/main/…/engine/assets/navigation/NavFormat.kt:47` |
| 10 | 10 lines × 2 | `engine-runtime/src/main/…/engine/assets/serialization/JomlSerializers.kt:136`; `engine-runtime/src/main/…/engine/assets/serialization/JomlSerializers.kt:174` |
| 10 | 10 lines × 2 | `engine-runtime/src/main/…/engine/assets/serialization/JomlSerializers.kt:121`; `engine-runtime/src/main/…/engine/assets/serialization/JomlSerializers.kt:159` |
| 10 | 10 lines × 2 | `engine-runtime/src/main/…/engine/assets/cooked/Astc.kt:59`; `engine-runtime/src/main/…/engine/assets/cooked/Etc2.kt:81` |
| 8 | 8 lines × 2 | `engine-runtime/src/main/…/engine/assets/foliage/FoliageAssets.kt:51`; `engine-runtime/src/main/…/engine/assets/loading/GuidAssetCache.kt:49` |

### SCR

Dead-code candidates: 16 declarations, 318 lines (high 0, medium 12, low 306); detekt: 1 unused imports, 0 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 4 groups, ~35 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 7 | medium | `engine-runtime/src/main/…/engine/scripting/api/ScriptApi.kt:369` class `NoScriptSaves` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-runtime/src/main/…/engine/scripting/api/ScriptApi.kt:532` fun `onCreate` | unreachable from entry points (ProGuard) though named in 5 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-runtime/src/main/…/engine/scripting/api/ScriptApi.kt:533` fun `onUpdate` | unreachable from entry points (ProGuard) though named in 6 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-runtime/src/main/…/engine/scripting/api/ScriptApi.kt:534` fun `onFixedUpdate` | unreachable from entry points (ProGuard) though named in 4 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-runtime/src/main/…/engine/scripting/api/ScriptApi.kt:535` fun `onDestroy` | unreachable from entry points (ProGuard) though named in 5 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-runtime/src/main/…/engine/scripting/host/ScriptHost.kt:130` fun `closeAll` | used only by 1 test file(s): delete with its tests, or wire it |
| 138 | low | `engine-runtime/src/main/…/engine/scripting/modules/ProjectCodeCompiler.kt:40` class `ProjectCodeCompiler` | used only by 2 test file(s): delete with its tests, or wire it; TLG-93 project Code/ modules: later slices wire it (docs/design/TLG-93.md) |
| 97 | low | `engine-runtime/src/main/…/engine/scripting/modules/ModuleClassScan.kt:22` class `ModuleClassScan` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read; TLG-93 project Code/ modules: later slices wire it (docs/design/TLG-93.md) |
| 19 | low | `engine-runtime/src/main/…/engine/scripting/modules/ModuleClasspath.kt:18` class `ModuleClasspath` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read; TLG-93 project Code/ modules: later slices wire it (docs/design/TLG-93.md) |
| 16 | low | `engine-runtime/src/main/…/engine/scripting/modules/CodeCompileResult.kt:6` class `CodeCompileResult` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read; TLG-93 project Code/ modules: later slices wire it (docs/design/TLG-93.md) |
| 15 | low | `engine-runtime/src/main/…/engine/scripting/completion/ApiCompletionProvider.kt:79` fun `parameterList` | unreachable (ProGuard) and its name is used nowhere else; signature help is documented in docs/scripting-completion.md; the editor does not call it |
| 9 | low | `engine-runtime/src/main/…/engine/scripting/modules/ModuleClassScan.kt:8` class `ModuleClassInfo` | used only by 1 test file(s): delete with its tests, or wire it; TLG-93 project Code/ modules: later slices wire it (docs/design/TLG-93.md) |
| 6 | low | `engine-runtime/src/main/…/engine/scripting/completion/Completion.kt:74` class `SignatureHelp` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read; signature help is documented in docs/scripting-completion.md; the editor does not call it |
| 4 | low | `engine-runtime/src/main/…/engine/scripting/completion/ApiIndex.kt:63` fun `withoutMembers` | no reference anywhere; unreachable from every entry point (ProGuard); signature help is documented in docs/scripting-completion.md; the editor does not call it |
| 1 | low | `engine-runtime/src/main/…/engine/ecs/systems/ScriptingSystem.kt:132` fun `registerHost` | used only by 1 test file(s): delete with its tests, or wire it; used in android/ |
| … | | 1 more in `docs/audit/cleanup-candidates.tsv` | |

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 16 | 8 lines × 3 | `engine-desktop/src/main/…/engine/scripting/host/TypeScriptHost.kt:82`; `engine-runtime/src/main/…/engine/scripting/host/KotlinScriptHost.kt:122`; `engine-runtime/src/main/…/engine/scripting/host/LuaScriptHost.kt:59` |
| 9 | 9 lines × 2 | `engine-desktop/src/main/…/engine/scripting/host/TypeScriptHost.kt:82`; `engine-runtime/src/main/…/engine/scripting/host/LuaScriptHost.kt:59` |
| 7 | 7 lines × 2 | `engine-desktop/src/main/…/engine/scripting/host/TypeScriptHost.kt:151`; `engine-runtime/src/main/…/engine/scripting/host/LuaScriptHost.kt:106` |
| 3 | 3 lines × 2 | `engine-desktop/src/main/…/engine/scripting/host/TypeScriptHost.kt:188`; `engine-runtime/src/main/…/engine/scripting/completion/ApiIndex.kt:70` |

### PHY

Dead-code candidates: 29 declarations, 116 lines (high 18, medium 94, low 4); detekt: 1 unused imports, 4 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 15 groups, ~106 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 28 | medium | `engine-runtime/src/main/…/engine/physics3d/fracture/MeshClipper.kt:206` fun `result` | unreachable from entry points (ProGuard) though named in 146 other main file(s): referenced only from dead code or stored and never read |
| 16 | medium | `engine-runtime/src/main/…/engine/physics3d/IkProbes.kt:135` fun `handPlant` | used only by 1 test file(s): delete with its tests, or wire it |
| 9 | high | `engine-runtime/src/main/…/engine/physics3d/IkProbes.kt:33` class `HandPlant` | unreachable (ProGuard) and its name is used nowhere else |
| 8 | medium | `engine-runtime/src/main/…/engine/physics3d/fracture/MeshClipper.kt:278` fun `clip` | unreachable from entry points (ProGuard) though named in 69 other main file(s): referenced only from dead code or stored and never read |
| 6 | medium | `engine-runtime/src/main/…/engine/physics3d/destruction/PrefracturedImport.kt:27` fun `build` | unreachable from entry points (ProGuard) though named in 97 other main file(s): referenced only from dead code or stored and never read |
| 5 | high | `engine-runtime/src/main/…/engine/physics3d/ScatterCollider3D.kt:140` fun `invalidateModels` | no reference anywhere; unreachable from every entry point (ProGuard) |
| 4 | medium | `engine-runtime/src/main/…/engine/physics3d/BodyDescription.kt:82` fun `rotationOf` | unreachable from entry points (ProGuard) though named in 2 other main file(s): referenced only from dead code or stored and never read |
| 4 | medium | `engine-runtime/src/main/…/engine/physics3d/CollisionMeshes.kt:50` fun `forRegistry` | unreachable from entry points (ProGuard) though named in 4 other main file(s): referenced only from dead code or stored and never read |
| 4 | medium | `engine-runtime/src/main/…/engine/physics3d/native/NativeLibraryLoader.kt:59` fun `resetForTests` | used only by 1 test file(s): delete with its tests, or wire it |
| 3 | medium | `engine-runtime/src/main/…/engine/physics3d/BodyFreezer.kt:52` fun `forget` | unreachable from entry points (ProGuard) though named in 11 other main file(s): referenced only from dead code or stored and never read |
| 3 | medium | `engine-runtime/src/main/…/engine/physics3d/CollisionMeshes.kt:100` fun `invalidate` | unreachable from entry points (ProGuard) though named in 40 other main file(s): referenced only from dead code or stored and never read |
| 3 | medium | `engine-runtime/src/main/…/engine/physics3d/fracture/FractureMesh.kt:26` fun `contentEquals` | unreachable from entry points (ProGuard) though named in 16 other main file(s): referenced only from dead code or stored and never read |
| 2 | high | `engine-runtime/src/main/…/engine/physics3d/simple/SimplePhysics3D.kt:135` fun `rotationOf` | fun (detekt, intra-file) |
| 2 | medium | `engine-runtime/src/main/…/engine/physics3d/destruction/BreakPreview.kt:40` fun `center` | unreachable from entry points (ProGuard) though named in 68 other main file(s): referenced only from dead code or stored and never read |
| 2 | medium | `engine-runtime/src/main/…/engine/physics3d/jolt/JoltConversions.kt:49` fun `isFractional` | used only by 1 test file(s): delete with its tests, or wire it |
| … | | 14 more in `docs/audit/cleanup-candidates.tsv` | |

detekt intra-file findings (high confidence, mostly 1 line each): `engine-runtime/src/main/…/engine/physics3d/fracture/CapTriangulator.kt:133` UnusedPrivateProperty `step`, `engine-runtime/src/main/…/engine/physics3d/fracture/CapTriangulator.kt:138` UnusedPrivateProperty `other`, `engine-runtime/src/main/…/engine/physics3d/fracture/CapTriangulator.kt:151` UnusedPrivateProperty `step`, `engine-runtime/src/main/…/engine/physics3d/fracture/RuntimeFracture.kt:233` UnusedPrivateProperty `attempt`.

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 22 | 22 lines × 2 | `engine-runtime/src/main/…/engine/physics3d/IPhysics3D.kt:36`; `engine-runtime/src/main/…/engine/physics3d/ScenePhysicsQueries.kt:10` |
| 11 | 11 lines × 2 | `engine-runtime/src/main/…/engine/physics3d/fracture/MeshClipper.kt:206`; `engine-runtime/src/main/…/engine/physics3d/fracture/MeshClipper.kt:239` |
| 10 | 10 lines × 2 | `engine-runtime/src/main/…/engine/physics3d/jolt/JoltContacts.kt:207`; `engine-runtime/src/main/…/engine/physics3d/jolt/JoltContacts.kt:233` |
| 7 | 7 lines × 2 | `engine-runtime/src/main/…/engine/physics3d/ShapeWireframe.kt:114`; `engine-runtime/src/main/…/engine/physics3d/destruction/HullWire.kt:71` |
| 7 | 7 lines × 2 | `engine-runtime/src/main/…/engine/physics3d/bullet/BulletPhysics3D.kt:211`; `engine-runtime/src/main/…/engine/physics3d/bullet/BulletPhysics3D.kt:234` |
| 6 | 6 lines × 2 | `engine-runtime/src/main/…/engine/physics3d/jolt/JoltJoints.kt:76`; `engine-runtime/src/main/…/engine/physics3d/jolt/JoltJoints.kt:141` |

### INP

Dead-code candidates: 42 declarations, 185 lines (high 19, medium 147, low 19); detekt: 0 unused imports, 5 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 2 groups, ~8 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 40 | medium | `engine-runtime/src/main/…/engine/input/InputTimeline.kt:86` fun `event` | unreachable from entry points (ProGuard) though named in 58 other main file(s): referenced only from dead code or stored and never read |
| 12 | medium | `engine-runtime/src/main/…/engine/input/InputTimeline.kt:67` fun `parse` | unreachable from entry points (ProGuard) though named in 47 other main file(s): referenced only from dead code or stored and never read |
| 10 | medium | `engine-runtime/src/main/…/engine/input/ActionMap.kt:86` fun `description` | unreachable from entry points (ProGuard) though named in 58 other main file(s): referenced only from dead code or stored and never read |
| 10 | medium | `engine-runtime/src/main/…/engine/input/BindingNames.kt:96` fun `allKeys` | used only by 1 test file(s): delete with its tests, or wire it |
| 9 | high | `engine-runtime/src/main/…/engine/input/InputHistory.kt:81` fun `firstInWindow` | unreachable (ProGuard) and its name is used nowhere else |
| 8 | medium | `engine-runtime/src/main/…/engine/input/InputHistory.kt:59` fun `velocity` | unreachable from entry points (ProGuard) though named in 32 other main file(s): referenced only from dead code or stored and never read |
| 6 | medium | `engine-runtime/src/main/…/engine/input/InputHistory.kt:51` fun `displacement` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 5 | high | `engine-runtime/src/main/…/engine/input/InputTimeline.kt:80` fun `parseElement` | unreachable (ProGuard) and its name is used nowhere else |
| 5 | medium | `engine-runtime/src/main/…/engine/ecs/systems/InputSystem.kt:77` fun `playTimeline` | used only by 1 test file(s): delete with its tests, or wire it |
| 5 | medium | `engine-runtime/src/main/…/engine/ecs/systems/InputSystem.kt:107` fun `playRumble` | used only by 1 test file(s): delete with its tests, or wire it |
| 5 | medium | `engine-runtime/src/main/…/engine/input/ActionMap.kt:280` fun `resetAll` | used only by 1 test file(s): delete with its tests, or wire it |
| 5 | medium | `engine-runtime/src/main/…/engine/input/TextInputBuffer.kt:22` fun `consumeText` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 4 | medium | `engine-runtime/src/main/…/engine/ecs/systems/InputSystem.kt:84` fun `stopTimeline` | used only by 1 test file(s): delete with its tests, or wire it |
| 4 | medium | `engine-runtime/src/main/…/engine/input/InputMapping.kt:25` fun `reset` | unreachable from entry points (ProGuard) though named in 115 other main file(s): referenced only from dead code or stored and never read |
| 4 | medium | `engine-runtime/src/main/…/engine/input/ScriptedInput.kt:34` fun `clear` | unreachable from entry points (ProGuard) though named in 284 other main file(s): referenced only from dead code or stored and never read |
| … | | 27 more in `docs/audit/cleanup-candidates.tsv` | |

detekt intra-file findings (high confidence, mostly 1 line each): `engine-runtime/src/main/…/engine/input/listeners/KeyListener.kt:18` UnusedParameter `window`, `engine-runtime/src/main/…/engine/input/listeners/KeyListener.kt:32` UnusedParameter `window`, `engine-runtime/src/main/…/engine/input/listeners/MouseListener.kt:56` UnusedParameter `window`, `engine-runtime/src/main/…/engine/input/listeners/MouseListener.kt:76` UnusedParameter `window`, `engine-runtime/src/main/…/engine/input/listeners/MouseListener.kt:93` UnusedParameter `window`.

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 4 | 4 lines × 2 | `engine-runtime/src/main/…/engine/input/InputHistory.kt:51`; `engine-runtime/src/main/…/engine/input/InputHistory.kt:59` |
| 4 | 4 lines × 2 | `engine-runtime/src/main/…/engine/input/InputHistory.kt:71`; `engine-runtime/src/main/…/engine/input/InputHistory.kt:83` |

### ECS

Dead-code candidates: 27 declarations, 130 lines (high 10, medium 114, low 6); detekt: 7 unused imports, 2 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 13 groups, ~62 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 28 | medium | `engine-runtime/src/main/…/engine/ecs/components/EnvironmentComponent.kt:113` fun `applyPreset` | unreachable from entry points (ProGuard) though named in 11 other main file(s): referenced only from dead code or stored and never read |
| 20 | medium | `engine-runtime/src/main/…/engine/ecs/components/GridLines.kt:34` fun `resetToDefaults` | used only by 1 test file(s): delete with its tests, or wire it |
| 11 | medium | `engine-runtime/src/main/…/engine/ecs/config/EnvironmentPreset.kt:3` class `EnvironmentPreset` | unreachable from entry points (ProGuard) though named in 2 other main file(s): referenced only from dead code or stored and never read |
| 10 | medium | `engine-runtime/src/main/…/engine/ecs/components/TerrainComponent.kt:185` fun `bigIslandTerrain` | used only by 1 test file(s): delete with its tests, or wire it |
| 10 | medium | `engine-runtime/src/main/…/engine/ecs/systems/GameObjectManager.kt:83` fun `getGameObject` | unreachable from entry points (ProGuard) though named in 5 other main file(s): referenced only from dead code or stored and never read |
| 7 | medium | `engine-runtime/src/main/…/engine/ecs/components/EnvironmentComponent.kt:142` fun `fog` | unreachable from entry points (ProGuard) though named in 11 other main file(s): referenced only from dead code or stored and never read |
| 5 | high | `engine-runtime/src/main/…/engine/ecs/components/DayNightCycleComponent.kt:33` fun `getFormattedTime` | name referenced nowhere else |
| 4 | medium | `engine-runtime/src/main/…/engine/ecs/components/GameComponents.kt:41` fun `isRegistered` | used only by 5 test file(s): delete with its tests, or wire it |
| 3 | high | `engine-runtime/src/main/…/engine/ecs/components/Component.kt:167` fun `initComponentIdCounter` | no reference anywhere; unreachable from every entry point (ProGuard) |
| 3 | medium | `engine-runtime/src/main/…/engine/ecs/Scene.kt:41` fun `toggleSelection` | used only by 1 test file(s): delete with its tests, or wire it |
| 3 | medium | `engine-runtime/src/main/…/engine/ecs/prefab/PrefabService.kt:129` fun `setOverride` | unreachable from entry points (ProGuard) though named in 2 other main file(s): referenced only from dead code or stored and never read |
| 3 | medium | `engine-runtime/src/main/…/engine/ecs/systems/EnvironmentSystem.kt:17` fun `applyPreset` | unreachable from entry points (ProGuard) though named in 11 other main file(s): referenced only from dead code or stored and never read |
| 3 | medium | `engine-runtime/src/main/…/engine/ecs/systems/EnvironmentSystem.kt:21` fun `reset` | unreachable from entry points (ProGuard) though named in 115 other main file(s): referenced only from dead code or stored and never read |
| 3 | medium | `engine-runtime/src/main/…/engine/ecs/systems/GameObjectManager.kt:94` fun `reset` | unreachable from entry points (ProGuard) though named in 115 other main file(s): referenced only from dead code or stored and never read |
| 1 | high | `engine-runtime/src/main/…/engine/ecs/GameObject.kt:183` fun `gameObjectIdCounter` | no reference anywhere; unreachable from every entry point (ProGuard) |
| … | | 12 more in `docs/audit/cleanup-candidates.tsv` | |

detekt intra-file findings (high confidence, mostly 1 line each): `engine-runtime/src/main/…/engine/ecs/components/SpriteRenderer.kt:17` UnusedParameter `logger`, `engine-runtime/src/main/…/engine/ecs/systems/RuntimeBreaker.kt:306` UnusedParameter `target`.

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 9 | 9 lines × 2 | `engine-runtime/src/main/…/engine/ecs/systems/CameraCycleSystem.kt:50`; `engine-runtime/src/main/…/engine/ecs/systems/FollowCameraSystem.kt:66` |
| 8 | 8 lines × 2 | `engine-runtime/src/main/…/engine/ecs/systems/SwimSystem.kt:138`; `engine-runtime/src/main/…/engine/ecs/systems/TraversalSystem.kt:125` |
| 6 | 6 lines × 2 | `engine-runtime/src/main/…/engine/ecs/components/ScatterItem.kt:87`; `engine-runtime/src/main/…/engine/ecs/components/ScatterItem.kt:98` |
| 6 | 6 lines × 2 | `engine-runtime/src/main/…/engine/ecs/components/BoxCollider3D.kt:10`; `engine-runtime/src/main/…/engine/ecs/components/CylinderCollider3D.kt:12` |
| 5 | 5 lines × 2 | `engine-runtime/src/main/…/engine/ecs/components/CompoundHullCollider3D.kt:25`; `engine-runtime/src/main/…/engine/ecs/components/CustomCollider3D.kt:11` |
| 5 | 5 lines × 2 | `engine-runtime/src/main/…/engine/ecs/components/CapsuleCollider3D.kt:9`; `engine-runtime/src/main/…/engine/ecs/components/CylinderCollider3D.kt:9` |

### SMP

Dead-code candidates: 13 declarations, 60 lines (high 1, medium 59, low 0); detekt: 1 unused imports, 0 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 20 groups, ~132 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 14 | medium | `engine-runtime/src/main/…/game/samples/MixamoParkourClips.kt:168` fun `author` | unreachable from entry points (ProGuard) though named in 14 other main file(s): referenced only from dead code or stored and never read |
| 13 | medium | `engine-runtime/src/main/…/game/samples/MixamoParkourClips.kt:152` fun `apexTime` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 11 | medium | `engine-runtime/src/main/…/game/samples/ParkourClips.kt:65` fun `author` | unreachable from entry points (ProGuard) though named in 14 other main file(s): referenced only from dead code or stored and never read |
| 8 | medium | `engine-runtime/src/main/…/game/samples/FeatureShowcase.kt:411` fun `ikCurveClip` | used only by 1 test file(s): delete with its tests, or wire it |
| 5 | medium | `engine-runtime/src/main/…/game/samples/FeatureShowcase.kt:404` fun `warpClip` | used only by 3 test file(s): delete with its tests, or wire it |
| 2 | medium | `engine-runtime/src/main/…/game/samples/ParkourClips.kt:62` fun `build` | unreachable from entry points (ProGuard) though named in 97 other main file(s): referenced only from dead code or stored and never read |
| 1 | high | `src/main/…/templates/MarbleRunTemplate.kt:56` val `MARBLE_RADIUS` | name referenced nowhere else |
| 1 | medium | `engine-runtime/src/main/…/game/samples/FeatureShowcase.kt:508` val `OCEAN_CLEARANCE` | used only by 1 test file(s): delete with its tests, or wire it |
| 1 | medium | `src/main/…/templates/AiKitManifest.kt:166` fun `skill` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `src/main/…/templates/BigIslandTemplate.kt:97` val `FLY_SPEED_FAST` | used only by 2 test file(s): delete with its tests, or wire it |
| 1 | medium | `src/main/…/templates/FpsArenaTemplate.kt:342` fun `playerOf` | used only by 1 test file(s): delete with its tests, or wire it |
| 1 | medium | `src/main/…/templates/RacingTemplate.kt:291` fun `carOf` | used only by 1 test file(s): delete with its tests, or wire it |
| 1 | medium | `src/main/…/templates/RacingTemplate.kt:293` fun `vehicleOf` | used only by 1 test file(s): delete with its tests, or wire it |

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 11 | 11 lines × 2 | `engine-runtime/src/main/…/game/samples/FeatureShowcase.kt:1478`; `engine-runtime/src/main/…/game/samples/FeatureShowcase.kt:1947` |
| 10 | 5 lines × 3 | `src/main/…/templates/FpsArenaTemplate.kt:303`; `src/main/…/templates/MarbleRunTemplate.kt:264`; `src/main/…/templates/RacingTemplate.kt:257` |
| 10 | 5 lines × 3 | `src/main/…/templates/MarbleRunTemplate.kt:277`; `src/main/…/templates/ParkourTemplate.kt:299`; `src/main/…/templates/RacingTemplate.kt:269` |
| 9 | 3 lines × 4 | `src/main/…/templates/FpsArenaTemplate.kt:240`; `src/main/…/templates/MarbleRunTemplate.kt:218`; `src/main/…/templates/ParkourTemplate.kt:258`; `src/main/…/templates/RacingTemplate.kt:192` |
| 9 | 9 lines × 2 | `src/main/…/templates/FpsArenaTemplate.kt:232`; `src/main/…/templates/RacingTemplate.kt:184` |
| 9 | 9 lines × 2 | `src/main/…/templates/FpsArenaTemplate.kt:215`; `src/main/…/templates/ParkourTemplate.kt:243` |

### ANI

Dead-code candidates: 26 declarations, 170 lines (high 17, medium 153, low 0); detekt: 4 unused imports, 0 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 2 groups, ~9 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 43 | medium | `engine-runtime/src/main/…/engine/animation/mocap/Bvh.kt:22` fun `write` | unreachable from entry points (ProGuard) though named in 88 other main file(s): referenced only from dead code or stored and never read |
| 39 | medium | `engine-runtime/src/main/…/engine/animation/CombatClips.kt:15` class `CombatClips` | used only by 2 test file(s): delete with its tests, or wire it |
| 21 | medium | `engine-runtime/src/main/…/engine/animation/edit/RootMotionBake.kt:15` class `RootMotionBake` | unreachable from entry points (ProGuard) though named in 4 other main file(s): referenced only from dead code or stored and never read |
| 10 | high | `engine-runtime/src/main/…/engine/animation/mocap/MocapSkeleton.kt:97` fun `restPositions` | no reference anywhere; unreachable from every entry point (ProGuard) |
| 8 | medium | `engine-runtime/src/main/…/engine/utils/SkeletonMath.kt:57` fun `resetToBindPose` | used only by 1 test file(s): delete with its tests, or wire it |
| 7 | medium | `engine-runtime/src/main/…/engine/animation/graph/ControllerParameters.kt:19` fun `usedNames` | used only by 1 test file(s): delete with its tests, or wire it |
| 6 | medium | `engine-runtime/src/main/…/engine/animation/edit/KeyEditing.kt:72` fun `retime` | unreachable from entry points (ProGuard) though named in 4 other main file(s): referenced only from dead code or stored and never read |
| 6 | medium | `engine-runtime/src/main/…/engine/animation/retarget/JointRemap.kt:60` fun `names` | unreachable from entry points (ProGuard) though named in 68 other main file(s): referenced only from dead code or stored and never read |
| 4 | medium | `engine-runtime/src/main/…/engine/animation/edit/KeyEditing.kt:31` fun `scaleKeys` | unreachable from entry points (ProGuard) though named in 2 other main file(s): referenced only from dead code or stored and never read |
| 4 | medium | `engine-runtime/src/main/…/engine/gameplay/appearance/SkeletonConfig.kt:29` fun `renameSlot` | used only by 1 test file(s): delete with its tests, or wire it |
| 3 | medium | `engine-runtime/src/main/…/engine/animation/edit/CurveEditing.kt:138` fun `displayValue` | used only by 1 test file(s): delete with its tests, or wire it |
| 2 | medium | `engine-runtime/src/main/…/engine/animation/edit/KeyEditing.kt:28` fun `moveKeys` | unreachable from entry points (ProGuard) though named in 2 other main file(s): referenced only from dead code or stored and never read |
| 2 | medium | `engine-runtime/src/main/…/engine/animation/retarget/JointRemap.kt:48` fun `remap` | unreachable from entry points (ProGuard) though named in 5 other main file(s): referenced only from dead code or stored and never read |
| 2 | medium | `engine-runtime/src/main/…/engine/animation/retarget/JointRemap.kt:56` fun `remap` | unreachable from entry points (ProGuard) though named in 5 other main file(s): referenced only from dead code or stored and never read |
| 2 | medium | `engine-runtime/src/main/…/engine/gameplay/appearance/SkeletonConfig.kt:25` fun `withSlot` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| … | | 11 more in `docs/audit/cleanup-candidates.tsv` | |

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 5 | 5 lines × 2 | `engine-runtime/src/main/…/engine/animation/ik/IkDebugDraw.kt:38`; `engine-runtime/src/main/…/engine/animation/ik/IkPass.kt:80` |
| 4 | 4 lines × 2 | `engine-runtime/src/main/…/engine/animation/graph/Pose.kt:51`; `engine-runtime/src/main/…/engine/animation/graph/Pose.kt:70` |

### GUI

Dead-code candidates: 10 declarations, 79 lines (high 0, medium 79, low 0); detekt: 1 unused imports, 0 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 9 groups, ~96 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 31 | medium | `engine-runtime/src/main/…/engine/ui/PauseMenu.kt:132` fun `snapshot` | unreachable from entry points (ProGuard) though named in 35 other main file(s): referenced only from dead code or stored and never read |
| 19 | medium | `engine-runtime/src/main/…/engine/ui/UiEditing.kt:43` fun `resize` | unreachable from entry points (ProGuard) though named in 26 other main file(s): referenced only from dead code or stored and never read |
| 15 | medium | `engine-runtime/src/main/…/engine/ui/PauseMenu.kt:112` fun `definition` | unreachable from entry points (ProGuard) though named in 20 other main file(s): referenced only from dead code or stored and never read |
| 4 | medium | `engine-runtime/src/main/…/engine/ui/UiEditing.kt:34` fun `move` | unreachable from entry points (ProGuard) though named in 66 other main file(s): referenced only from dead code or stored and never read |
| 3 | medium | `engine-runtime/src/main/…/engine/ui/PauseMenu.kt:42` class `PauseMenuEntry` | used only by 1 test file(s): delete with its tests, or wire it |
| 3 | medium | `engine-runtime/src/main/…/engine/ui/UiEditing.kt:221` fun `pick` | unreachable from entry points (ProGuard) though named in 44 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-runtime/src/main/…/engine/ui/PauseMenu.kt:274` fun `shownOptions` | used only by 1 test file(s): delete with its tests, or wire it |
| 1 | medium | `engine-runtime/src/main/…/engine/ui/PauseMenu.kt:373` fun `toggle` | unreachable from entry points (ProGuard) though named in 26 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-runtime/src/main/…/engine/ui/UiMap.kt:45` fun `toWorldX` | unreachable from entry points (ProGuard) though named in 2 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-runtime/src/main/…/engine/ui/UiMap.kt:46` fun `toWorldZ` | used only by 1 test file(s): delete with its tests, or wire it |

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 24 | 24 lines × 2 | `engine-runtime/src/main/…/engine/ui/ContainerScreen.kt:98`; `engine-runtime/src/main/…/engine/ui/InventoryScreen.kt:202` |
| 15 | 15 lines × 2 | `engine-runtime/src/main/…/engine/ui/ContainerScreen.kt:286`; `engine-runtime/src/main/…/engine/ui/InventoryScreen.kt:428` |
| 12 | 12 lines × 2 | `engine-runtime/src/main/…/engine/ui/InventoryScreen.kt:131`; `engine-runtime/src/main/…/engine/ui/PauseMenu.kt:75` |
| 11 | 11 lines × 2 | `engine-runtime/src/main/…/engine/ui/ContainerScreen.kt:58`; `engine-runtime/src/main/…/engine/ui/InventoryScreen.kt:135` |
| 8 | 8 lines × 2 | `engine-runtime/src/main/…/engine/ui/ContainerScreen.kt:249`; `engine-runtime/src/main/…/engine/ui/InventoryScreen.kt:381` |
| 8 | 8 lines × 2 | `engine-runtime/src/main/…/engine/ui/ContainerScreen.kt:77`; `engine-runtime/src/main/…/engine/ui/InventoryScreen.kt:159` |

### TLG

Dead-code candidates: 4 declarations, 125 lines (high 122, medium 3, low 0); detekt: 0 unused imports, 1 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 0 groups, ~0 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 88 | high | `engine-desktop/src/main/…/engine/utils/testing/VisualAssertion.kt:10` class `VisualAssertion` | unreachable (ProGuard) and its name is used nowhere else |
| 34 | high | `engine-desktop/src/main/…/engine/utils/testing/FrameCapture.kt:13` class `FrameCapture` | unreachable (ProGuard) and its name is used nowhere else |
| 2 | medium | `engine-desktop/src/main/…/engine/launcher/GameMain.kt:189` fun `loadProjectAndIcon` | used only by 3 test file(s): delete with its tests, or wire it |
| 1 | medium | `engine-desktop/src/main/…/engine/launcher/GameMain.kt:172` fun `readFileHeader` | used only by 2 test file(s): delete with its tests, or wire it |

detekt intra-file findings (high confidence, mostly 1 line each): `engine-desktop/src/main/…/engine/launcher/GameMain.kt:132` UnusedParameter `project`.

### AND

Dead-code candidates: 7 declarations, 64 lines (high 0, medium 15, low 49); detekt: 0 unused imports, 1 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 6 groups, ~37 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 4 | medium | `engine-desktop/src/main/…/engine/export/android/BinaryManifest.kt:51` fun `attributes` | unreachable from entry points (ProGuard) though named in 9 other main file(s): referenced only from dead code or stored and never read |
| 3 | medium | `engine-desktop/src/main/…/engine/export/android/BinaryManifest.kt:142` fun `describe` | unreachable from entry points (ProGuard) though named in 4 other main file(s): referenced only from dead code or stored and never read |
| 3 | medium | `engine-desktop/src/main/…/engine/export/android/ProtoMessage.kt:60` fun `remove` | unreachable from entry points (ProGuard) though named in 167 other main file(s): referenced only from dead code or stored and never read |
| 2 | medium | `engine-desktop/src/main/…/engine/export/android/BinaryManifest.kt:57` fun `packageId` | unreachable from entry points (ProGuard) though named in 9 other main file(s): referenced only from dead code or stored and never read |
| 2 | medium | `engine-desktop/src/main/…/engine/export/android/ProtoManifest.kt:60` fun `packageId` | unreachable from entry points (ProGuard) though named in 9 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-runtime/src/main/…/engine/render/rhi/gles/Gles.kt:6` val `INVALID_OPERATION` | used only by 1 test file(s): delete with its tests, or wire it |
| 49 | low | `android/src/main/…/android/EglProbe.kt:15` object `EglProbe` | used only by 0 test file(s): delete with its tests, or wire it; used in android/ |

detekt intra-file findings (high confidence, mostly 1 line each): `engine-runtime/src/main/…/engine/render/rhi/gles/GlesDevice.kt:237` UnusedPrivateProperty `i`.

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 9 | 9 lines × 2 | `engine-desktop/src/main/…/engine/export/android/AabAssembler.kt:42`; `engine-desktop/src/main/…/engine/export/android/ApkAssembler.kt:92` |
| 9 | 9 lines × 2 | `engine-desktop/src/main/…/engine/export/android/AabAssembler.kt:69`; `engine-desktop/src/main/…/engine/export/android/ApkAssembler.kt:116` |
| 6 | 6 lines × 2 | `engine-desktop/src/main/…/engine/export/android/AabAssembler.kt:99`; `engine-desktop/src/main/…/engine/export/android/ApkAssembler.kt:144` |
| 5 | 5 lines × 2 | `engine-desktop/src/main/…/engine/export/android/ApkTools.kt:94`; `engine-desktop/src/main/…/engine/export/android/ScriptDexer.kt:126` |
| 4 | 4 lines × 2 | `engine-desktop/src/main/…/engine/export/android/AabAssembler.kt:36`; `engine-desktop/src/main/…/engine/export/android/ApkAssembler.kt:86` |
| 4 | 4 lines × 2 | `engine-desktop/src/main/…/engine/export/android/AabAssembler.kt:106`; `engine-desktop/src/main/…/engine/export/android/ApkAssembler.kt:154` |

### VK

Dead-code candidates: 8 declarations, 53 lines (high 7, medium 46, low 0); detekt: 5 unused imports, 1 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 6 groups, ~40 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 21 | medium | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkResources.kt:513` fun `read` | unreachable from entry points (ProGuard) though named in 136 other main file(s): referenced only from dead code or stored and never read |
| 11 | medium | `engine-runtime/src/main/…/engine/render/rhi/vulkan/GlslToVulkan.kt:178` class `ClipSpace` | used only by 2 test file(s): delete with its tests, or wire it |
| 7 | high | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkCore.kt:120` fun `imageMemory` | no reference anywhere; unreachable from every entry point (ProGuard) |
| 7 | medium | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VulkanDevice.kt:252` class `RhiBackend` | used only by 22 test file(s): delete with its tests, or wire it |
| 3 | medium | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkSwapchain.kt:105` fun `invalidate` | unreachable from entry points (ProGuard) though named in 40 other main file(s): referenced only from dead code or stored and never read |
| 2 | medium | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkDescriptors.kt:61` fun `counts` | unreachable from entry points (ProGuard) though named in 4 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkCore.kt:204` fun `validationLayerInstalled` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VulkanDevice.kt:247` fun `validationLayerInstalled` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |

detekt intra-file findings (high confidence, mostly 1 line each): `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkCommands.kt:68` UnusedPrivateProperty `framesInFlight`.

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 16 | 16 lines × 2 | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkCommands.kt:335`; `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkCommands.kt:376` |
| 7 | 7 lines × 2 | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkResources.kt:590`; `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkSwapchain.kt:155` |
| 5 | 5 lines × 2 | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkResources.kt:405`; `engine-desktop/src/main/…/engine/render/rhi/vulkan/VulkanDevice.kt:198` |
| 4 | 4 lines × 2 | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkSwapchain.kt:162`; `engine-desktop/src/main/…/engine/render/rhi/vulkan/VulkanDevice.kt:198` |
| 4 | 4 lines × 2 | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkResources.kt:405`; `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkSwapchain.kt:162` |
| 4 | 4 lines × 2 | `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkSwapchain.kt:166`; `engine-desktop/src/main/…/engine/render/rhi/vulkan/VulkanDevice.kt:202` |

### AUD

Dead-code candidates: 15 declarations, 63 lines (high 5, medium 57, low 1); detekt: 1 unused imports, 0 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 0 groups, ~0 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 21 | medium | `engine-runtime/src/main/…/engine/audio/Mixer.kt:146` fun `snapshot` | unreachable from entry points (ProGuard) though named in 35 other main file(s): referenced only from dead code or stored and never read |
| 7 | medium | `engine-runtime/src/main/…/engine/audio/AudioBackend.kt:40` class `AudioBackend` | used only by 2 test file(s): delete with its tests, or wire it |
| 7 | medium | `engine-runtime/src/main/…/engine/audio/SpatialAudio.kt:44` fun `pan` | unreachable from entry points (ProGuard) though named in 4 other main file(s): referenced only from dead code or stored and never read |
| 5 | high | `engine-runtime/src/main/…/engine/audio/AudioEngine.kt:103` fun `makeContextCurrent` | no reference anywhere; unreachable from every entry point (ProGuard) |
| 5 | medium | `engine-runtime/src/main/…/engine/ecs/components/AudioComponent.kt:64` fun `pause` | unreachable from entry points (ProGuard) though named in 27 other main file(s): referenced only from dead code or stored and never read |
| 3 | medium | `engine-runtime/src/main/…/engine/ecs/components/AudioComponent.kt:70` fun `applyVolume` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 3 | medium | `engine-runtime/src/main/…/engine/ecs/components/AudioComponent.kt:74` fun `apply3D` | used only by 1 test file(s): delete with its tests, or wire it |
| 3 | medium | `engine-runtime/src/main/…/engine/ecs/components/AudioComponent.kt:78` fun `applyLooping` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 3 | medium | `src/main/…/editor/imgui/components/AudioComponent.kt:33` fun `trackAudioDraft` | used only by 1 test file(s): delete with its tests, or wire it |
| 1 | medium | `engine-runtime/src/main/…/engine/assets/loaders/SoundLoader.kt:63` fun `decodeWav` | used only by 3 test file(s): delete with its tests, or wire it |
| 1 | medium | `engine-runtime/src/main/…/engine/audio/AudioEngine.kt:40` fun `currentConfig` | used only by 1 test file(s): delete with its tests, or wire it |
| 1 | medium | `engine-runtime/src/main/…/engine/audio/AudioEngine.kt:99` fun `getContext` | used only by 1 test file(s): delete with its tests, or wire it |
| 1 | medium | `engine-runtime/src/main/…/engine/audio/SurfaceAudio.kt:145` fun `gainOf` | used only by 1 test file(s): delete with its tests, or wire it |
| 1 | medium | `engine-runtime/src/main/…/engine/audio/VoiceManager.kt:24` fun `isActive` | unreachable from entry points (ProGuard) though named in 14 other main file(s): referenced only from dead code or stored and never read |
| 1 | low | `engine-runtime/src/main/…/engine/audio/AudioDevice.kt:100` val `SAMPLE_OFFSET` | used only by 1 test file(s): delete with its tests, or wire it; used in android/ |

### CLI

Dead-code candidates: 2 declarations, 40 lines (high 0, medium 40, low 0); detekt: 2 unused imports, 0 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 4 groups, ~23 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 39 | medium | `tools/cli/src/main/…/cli/CliDocs.kt:10` class `CliDocs` | used only by 1 test file(s): delete with its tests, or wire it |
| 1 | medium | `src/main/…/editor/operations/AssetOps.kt:187` fun `writeConfigFile` | unreachable from entry points (ProGuard) though named in 5 other main file(s): referenced only from dead code or stored and never read |

Duplicate code (CPD):

| Removable | Clone | Locations |
|---:|---|---|
| 7 | 7 lines × 2 | `src/main/…/editor/operations/PrefabOps.kt:109`; `src/main/…/editor/operations/PrefabOps.kt:124` |
| 6 | 6 lines × 2 | `src/main/…/editor/operations/EntityOps.kt:167`; `src/main/…/editor/operations/EntityOps.kt:185` |
| 6 | 6 lines × 2 | `src/main/…/editor/operations/TerrainOps.kt:116`; `src/main/…/editor/operations/TerrainOps.kt:154` |
| 4 | 4 lines × 2 | `src/main/…/editor/operations/AnimationOps.kt:234`; `src/main/…/editor/operations/AnimationOps.kt:249` |

### GPL

Dead-code candidates: 11 declarations, 57 lines (high 0, medium 57, low 0); detekt: 12 unused imports, 0 other intra-file findings; CPD clones (≥ 50 tokens) inside the domain: 0 groups, ~0 removable lines.

| Lines | Confidence | Candidate | Reason |
|---:|---|---|---|
| 20 | medium | `engine-runtime/src/main/…/game/skateboard/SkateboardController.kt:8` class `SkateboardController` | used only by 1 test file(s): delete with its tests, or wire it |
| 7 | medium | `engine-runtime/src/main/…/game/input/FlickRecognizer.kt:58` fun `recognize` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |
| 6 | medium | `engine-runtime/src/main/…/game/player/SkateStateComponent.kt:117` fun `toConfig` | unreachable from entry points (ProGuard) though named in 6 other main file(s): referenced only from dead code or stored and never read |
| 6 | medium | `engine-runtime/src/main/…/game/skateboard/Stance.kt:3` class `Stance` | used only by 1 test file(s): delete with its tests, or wire it |
| 4 | medium | `engine-runtime/src/main/…/game/items/SkateItems.kt:19` fun `load` | unreachable from entry points (ProGuard) though named in 120 other main file(s): referenced only from dead code or stored and never read |
| 4 | medium | `engine-runtime/src/main/…/game/player/SkateCharacter.kt:163` fun `update` | unreachable from entry points (ProGuard) though named in 210 other main file(s): referenced only from dead code or stored and never read |
| 4 | medium | `engine-runtime/src/main/…/game/player/SkateCharacter.kt:227` fun `standalone` | used only by 10 test file(s): delete with its tests, or wire it |
| 3 | medium | `engine-runtime/src/main/…/game/player/SkateCharacter.kt:232` fun `components` | unreachable from entry points (ProGuard) though named in 515 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-runtime/src/main/…/engine/assets/prefab/PrefabsGenerator.kt:389` val `DEFAULT_SCENE` | used only by 6 test file(s): delete with its tests, or wire it |
| 1 | medium | `engine-runtime/src/main/…/game/net/SkaterPredictionStep.kt:134` fun `state` | unreachable from entry points (ProGuard) though named in 174 other main file(s): referenced only from dead code or stored and never read |
| 1 | medium | `engine-runtime/src/main/…/game/player/SkateCharacter.kt:207` fun `writeAnimationParameters` | unreachable from entry points (ProGuard) though named in 1 other main file(s): referenced only from dead code or stored and never read |

### QA

See [Tests (QA)](#tests-qa) below.

### Cross-owner clones

| Removable | Owners | Locations |
|---:|---|---|
| 34 | ECS+GPL | `engine-runtime/src/main/…/engine/ecs/systems/DestructionDustSystem.kt:71`; `engine-runtime/src/main/…/game/player/SkateSurfaceParticles.kt:155` |
| 17 | AUD+LEAD? | `engine-runtime/src/main/…/engine/audio/Mixer.kt:9`; `engine-runtime/src/main/…/engine/settings/AudioSettings.kt:8` |
| 12 | AND+REN | `engine-desktop/src/main/…/engine/render/rhi/opengl/GlRenderTarget.kt:51`; `engine-runtime/src/main/…/engine/render/rhi/gles/GlesRenderTarget.kt:39` |
| 12 | AND+REN | `engine-desktop/src/main/…/engine/render/rhi/opengl/GlCommandList.kt:110`; `engine-runtime/src/main/…/engine/render/rhi/gles/GlesCommandList.kt:99` |
| 12 | AND+REN | `engine-desktop/src/main/…/engine/render/rhi/opengl/GlVertexInput.kt:26`; `engine-runtime/src/main/…/engine/render/rhi/gles/GlesVertexLayout.kt:12` |
| 11 | ANI+LEAD? | `engine-runtime/src/main/…/engine/animation/ik/IkDebugDraw.kt:72`; `engine-runtime/src/main/…/engine/gameplay/traversal/TraversalSensor.kt:244` |
| 9 | ANI+SMP | `engine-runtime/src/main/…/engine/animation/CombatClips.kt:41`; `engine-runtime/src/main/…/game/samples/ParkourClips.kt:55` |
| 8 | AND+TLG | `android/src/main/…/android/game/EngineGame.kt:153`; `engine-desktop/src/main/…/engine/launcher/GameMain.kt:105` |
| 8 | AND+TLG | `android/src/main/…/android/game/EngineGame.kt:177`; `engine-desktop/src/main/…/engine/launcher/GameMain.kt:120` |
| 7 | AND+REN | `engine-desktop/src/main/…/engine/render/rhi/opengl/GlCommandList.kt:77`; `engine-runtime/src/main/…/engine/render/rhi/gles/GlesCommandList.kt:65` |
| 7 | REN+VK | `engine-desktop/src/main/…/engine/render/rhi/opengl/GlTexture.kt:106`; `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkResources.kt:436` |
| 7 | REN+VK | `engine-desktop/src/main/…/engine/render/rhi/opengl/GlTexture.kt:144`; `engine-desktop/src/main/…/engine/render/rhi/vulkan/VkResources.kt:500` |

## Tests (QA)

The dead-code tools analyse production code. For tests, this section lists the quarantine folder and the duplication.

- `src/test-quarantine/` (2 118 lines, high confidence): `GridLinesTest` 516, `ProjectActionHandlerTest` 335,
  `SceneActionHandlerTest` 302, `RenderPipelineTest` 262, `PhysicsComponentTest` 216, `PointLightComponentsTest` 183,
  `SceneActionHandlerTargetingTest` 83, `ViewportActionHandlerDuplicateFlowTest` 82, `PlayerStateManagerTest` 78,
  `GameObjectManagerTest` 61.
- Duplicated test code, CPD at 60 tokens: 579 groups, 4 100 distinct duplicated lines. Files with the most duplicated
  lines: `editor/ui/windows/animation/AnimatorWindowRenderTest.kt` 128, `engine/render/rhi/vulkan/ShowcaseParityViews.kt`
  82, `VulkanSkinnedClothesParityGpuTest` 64, `TraversalSensorTest` 55 (51 lines copied from the `BoxWorld` fixture),
  `ProjectManagerCreateTest` 55, `ApkAssemblerTest` 48 (27 lines shared with `AabAssemblerTest`),
  `TerrainInspectorShowcaseTest` 44, `VulkanShadowParityGpuTest` 44.
- detekt in tests: 133 unused imports, plus unused locals and fields in about 25 tests (listed in the QA row of the
  candidates file). Many are setup objects built only for their side effects (`InventorySystem(...).also { it.init(scene) }`):
  check each before you remove it.

## Reproduce

From the repo root, in WSL, with java 17+ (any JDK; the scripts never call Gradle), python3, curl, unzip and rsync.
First compile, so ProGuard reads current classes:

```bash
tools/herdr/build.sh compile
tools/herdr/build.sh compile --module tools:cli
tools/herdr/build.sh compile --module tools:mcp
tools/scripts/cleanup_report.sh /tmp/qa50          # downloads detekt-cli, PMD and ProGuard into /tmp/qa50/tools
```

`cleanup_report.sh` writes `cleanup-candidates.tsv` and `sections.md` (the per-owner tables above) to the work folder, and prints
the CPD totals. The steps it runs:

```bash
# detekt (no baseline), unused rules on top of the defaults
java -jar detekt-cli-1.23.8-all.jar --input <main and test source roots> \
  --config tools/scripts/cleanup_report_detekt.yml --build-upon-default-config --report txt:detekt.txt --jvm-target 17
# CPD
pmd cpd --language kotlin --minimum-tokens 50 --dir <main roots> --format xml > cpd-main50.xml
pmd cpd --language kotlin --minimum-tokens 75 --ignore-identifiers --ignore-literals --dir <main roots> --format xml > cpd-main-struct.xml
pmd cpd --language kotlin --minimum-tokens 60 --dir <test roots> --format xml > cpd-test60.xml
python3 -I tools/scripts/cleanup_report_cpd.py cpd-main50.xml <source-prefix> 40      # top clone groups
# name cross-reference scan
python3 -I tools/scripts/cleanup_report_names.py . dead.tsv
# ProGuard reachability
python3 -I tools/scripts/cleanup_report_proguard_conf.py . <gradle files-2.1> <jdk17 jmods> <work> > pg.pro
java -jar proguard-7.6.1/lib/proguard.jar @pg.pro            # writes usage.txt
python3 -I tools/scripts/cleanup_report_proguard_usage.py usage.txt . pg.tsv
# merge and render
python3 -I tools/scripts/cleanup_report_merge.py . dead.tsv pg.tsv detekt.txt <source-prefix> cleanup-candidates.tsv
python3 -I tools/scripts/cleanup_report_sections.py cleanup-candidates.tsv cpd-main50.xml <source-prefix> > sections.md
```

Run time on the herd host: detekt about 1 min, CPD under 10 s, name scan about 2 min, ProGuard about 10 min (it reads
the Gradle cache over `/mnt/c`).

## Notes for filing tasks

- One cleanup task per owner from the tables is the natural slicing. Start with the high rows; the medium rows need
  the owner to check them, the low rows need a decision.
- Items 1 and 2 (QA), 3 and 13 (EDT), and 7 (REN) are the largest single pieces of work.
- Item 6 (NET) and BUG-033 (splash) are decisions to wire or remove, not cleanups.
- After the cleanups, re-baseline detekt (`tools/herdr/build.sh lint --baseline`, a QA step), so the baselines stop
  holding findings that are gone.

## After the cleanups (QA-60)

Snapshot: `agents/qa` with master `006c0bdce` merged (all 18 cleanup tasks QA-58, QA-59, EDT-198, REN-106, AST-88,
ANI-63, INP-32, PHY-69, GUI-41, AUD-29, VK-21, CLI-15, AND-24, SCR-35, TLG-99, ECS-57, GPL-95, SMP-11 on master).
`tools/scripts/cleanup_report.sh` rerun on this tree; `docs/audit/cleanup-candidates.tsv` above stays the QA-50 snapshot.

Lines removed by the cleanup tasks (one commit each, `git show --numstat`, from `1ae43cddf`):

| | Added | Deleted | Net |
|---|---:|---:|---:|
| Kotlin (`.kt`, including `src/test-quarantine/`) | 3 444 | 10 056 | −6 612 |
| All files | 3 702 | 10 125 | −6 423 |

Largest: QA-59 (shared test fixtures) −1 724, QA-58 (quarantined tests) −2 125, EDT-198 (one-value commands) −1 036,
ECS-57 −817, REN-106 −258, AST-88 −209, TLG-99 −146. The gross code size still grew in the same period (main
Kotlin files 1 748 → 1 759): master landed features alongside the cleanups.

Detectors, before (QA-50) → after:

| Measure | Before | After |
|---|---:|---:|
| Candidates (`cleanup-candidates.tsv` rows) | 946 (5 396 lines) | 428 (3 190 lines) |
| high confidence | 420 (744 lines) | 48 (78 lines) |
| medium confidence | 415 (2 709 lines) | 279 (1 496 lines) |
| low confidence (planned features, caveats) | 111 (1 943 lines) | 101 (1 616 lines) |
| detekt `UnusedImports` (no baseline) | 268 | 3 |
| detekt unused private members, parameters | 59 | 37 (23 in tests) |
| CPD main ≥ 50 tokens | 216 groups, 1 663 distinct lines | 190 groups, 1 261 distinct lines |
| CPD tests ≥ 60 tokens | 579 groups, 4 100 distinct lines | 390 groups, 2 743 distinct lines |
| CPD main ≥ 75 tokens, structural | n/a | 60 groups, 546 distinct lines |
| `src/test-quarantine/` files | 10 | 0 |

detekt baselines (`build.sh lint --baseline`; entries before → after; no entry added):

| Baseline | Before | After | Removed |
|---|---:|---:|---:|
| `detekt-baseline.xml` (root) | 10 090 | 9 967 | 123 (102 `MaxLineLength`, 11 `EmptyFunctionBlock`, 2 `NoUnusedImports`, …) |
| `engine-runtime/detekt-baseline.xml` | 4 568 | 4 535 | 33 (22 `MaxLineLength`, 4 `NoUnusedImports`, …) |
| `tools/cli/detekt-baseline.xml` | 190 | 189 | 1 |
| `engine-desktop`, `tools/mcp`, `android` | 424, 69, 208 | unchanged | 0 |
| Total | 15 549 | 15 392 | 157 |

`NoUnusedImports` (ktlint) still held in the baselines, 9 imports in 6 files (owners to delete them, then re-baseline):
- `engine-desktop/.../engine/core/Window.kt:24-26`: `glfwGetMonitorPos`, `glfwGetPrimaryMonitor`, `glfwGetVideoMode`
  (the code calls them as `GLFW.x`).
- `engine-desktop/.../engine/platform/SteamPlatformServices.kt:4`: `SteamAPICall`.
- `engine-runtime/.../engine/project/Project.kt:4`: `resolveSeed` (named only in a comment).
- `src/main/.../editor/ui/windows/project/ProjectSettingsWindow.kt:39-40`: `imgui.internal.ImGui.endChild`, `inputText`.
- `src/main/.../editor/ui/windows/settings/EditorSettingsWindow.kt:34`: `imgui.internal.ImGui.separator`.
- `src/main/.../templates/showcase/FeatureShowcase.kt:17`: `com.pafoid.skate.engine.assets.Assets` (only the string
  `"Assets/…"` uses the name).

QA-65 deleted these 9 imports and their 6 baseline entries: unused imports (detekt `UnusedImports` and ktlint
`NoUnusedImports`) are now **0** in main code and tests (the 3 detekt findings above were among the 9), and no baseline holds a `NoUnusedImports` entry. `build.sh lint` is clean
on root, `engine-runtime`, `engine-desktop`, `tools:cli` and `tools:mcp`.
