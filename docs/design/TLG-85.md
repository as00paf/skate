# TLG-85: Engine/game separation

Status: **revision 2, awaiting approval.** Revised after the lead's review and the human's answers (2026-12-14):
Q1 = option A plus script bindings for the same hooks; Q2 = skate mechanics are a built-in engine feature and the
skate HUD is deleted; Q3 = Skate stays the default template until the samples overhaul (lead). Author: skate-tooling.
Context: docs/plans/phase-61.md step 1. Measured on master `cdafbc197` with `graphify explain`, import scans and
`wc -l` (physical lines).

## 1. Summary

The engine should have built-in skate mechanics, but today they sit in the wrong place, in the wrong shape:

- they live in a `com.pafoid.skate.game.*` package inside `:engine-runtime` (38 files, 3,805 lines), next to a
  2,411-line `game/samples` (the Feature Showcase builder), as if they were a game;
- they are switched on by `SkateGameplay.register()/install()` from four entry points (editor, CLI/MCP session,
  desktop game, Android player), not like the engine's other gameplay features (swim, traversal, locomotion), which
  `Engine.initializeSystems` installs and which act only on entities that carry their components;
- they come with a HUD that only existed for testing;
- the engine package holds sample content (the Feature Showcase) that belongs to the editor's templates;
- every exported game jar also carries the editor's classes;
- a user project can only add per-entity scripts: it cannot create components or systems, or use the hooks
  (component and system registration, action presets, item sets, game options) the skate code uses.

Proposal:

1. **Skate is an engine feature like swim**: logic in `com.pafoid.skate.engine.gameplay.skate`, its components and
   systems in `engine/ecs/components` and `engine/ecs/systems`, installed by the engine for every project, idle unless
   a scene has a skater. `SkateGameplay` and its four call sites go. The `com.pafoid.skate.game` package disappears.
2. **The skate HUD is deleted** (`SkateHudSystem`, `GameUi`, `ControlHints`, the HUD spawn and strings). Skate events
   (`TrickCompleted`, combo, balance) stay public so a game builds its own HUD.
3. **Samples leave the engine**: the Feature Showcase moves to the editor's templates; MainScene stays the Skate
   template's scene that showcases the mechanics.
4. **The launcher leaves the `game` package** (`engine.launcher`), and the game jar stops packing the editor.
5. **Games bring their own code without a JDK or Gradle** (S8, a TLG+SCR design note): a project `Code/` folder
   compiled by the embedded Kotlin compiler into the project's `GameModule`, and script bindings for the same engine
   hooks.
6. **A boundary guard** (§7) for engine vs editor/templates/samples lands first, with a shrinking allowlist.

## 2. Inventory

### 2.1 Skate code in the `game` package of `:engine-runtime`

| Where | Files | Lines | What | Fate |
|---|---|---|---|---|
| `game/player` | 15 | 1,868 | skate state machine, tricks, combos, surfaces, landing look, bail craters, `SkateGameplay` | engine (`SkateGameplay` dissolved) |
| `game/input` | 7 | 703 | trick control schemes, flick recognizer, skate actions and intent | engine |
| `game/prefabs` | 7 | 669 | `PrefabCatalog`/`PrefabType`/`MaterialType`, `Skater`, `Skateboard`, skatepark shapes, `Floor` | engine (`engine/assets/prefab`, `engine/gameplay/skate`) |
| `game/net` | 2 | 181 | skater prediction model | engine |
| `game/skateboard`, `game/items` | 4 | 63 | stance, board controller, skate item set | engine |
| `game/ui` | 3 | 321 | `SkateHudSystem` (250), `ControlHints` (58), `GameUi` (13) | **deleted** |
| `game/samples` | 4 | 2,411 | `FeatureShowcase` (2,125, editor-time builder), Mixamo/Quaternius clip catalogs (286) | showcase to templates; catalogs to engine defaults |

Components: `SkateStateComponent`, `SkateComboComponent`, `SkateTrickInputComponent`, `SkateboardController`.
Systems: `SkateIntentSystem`, `SkateStateSystem`, `SkateSurfaceSystem`, `SkateSurfaceAudioSystem`,
`SkateSurfaceParticlesSystem`, `SkateLandingLookSystem`, `SkateBailCraterSystem` (and `SkateHudSystem`, deleted).

### 2.2 How skate is switched on today

`SkateGameplay.register()` adds the skate components to `GameComponents` (the registry for components the engine
cannot name), skate action presets, the skate item set and the skater prediction model. `install(engine)` adds the
eight systems, two game options (control scheme, control hints) and the `SpotCameraSystem` for skaters. Called from:

- `src/main/kotlin/com/pafoid/skate/Main.kt` (editor)
- `editor/operations/HeadlessEditorSession.kt` (CLI and MCP)
- `engine-desktop/.../game/GameMain.kt` (desktop export)
- `android/.../android/game/EngineGame.kt` (Android export)

Built-in features instead go through `Engine.initializeSystems` (`SwimSystem`, `TraversalSystem`, `LocomotionSystem`,
...) and the editor's `Component.kt` type registry. Skate joins them.

### 2.3 Engine code and sample content in the wrong place

| Where | Lines | Fate |
|---|---|---|
| `engine-desktop/.../game/` (`GameMain`, `GameLoop`, `GameView`, `GameStartup`, `GameGraphics`, `GameBin`) | 500 | the engine's desktop launcher; package `com.pafoid.skate.engine.launcher` (`gameJar` Main-Class, `runGame`, the Android player's imports) |
| `game/samples/FeatureShowcase.kt` + `engine-runtime/src/main/resources/samples/showcase/*.kts` | 2,125 | editor templates (`templates/showcase`), beside `FeatureShowcaseTemplate` its only caller |
| `PrefabsGenerator.spawnHud` and the HUD names | ~55 | deleted with the HUD |
| `PrefabsGenerator` MainScene content (skatepark, camera spots, trail patches, swim basin) | ~150 | stays engine (it generates the default skate project, rule 8), reviewed in S4 against the showcase |

Skate content already in `engine/` (`DeckFeet`, `PushStride`, `FootIkSystem` deck mode, `IkPresets.SKATER`,
`TrickCompleted`, `EngineDefaults` skate models, animations, `skater.character.json`) is correct where it is once
skate is an engine feature; it stays.

### 2.4 Editor, templates and tools

19 editor/template files import `com.pafoid.skate.game.*` (prefab catalog users, `SkateStateInspector`,
`Component.kt`, `InspectorEditTracker`, `Main.kt`, `HeadlessEditorSession`, `SkateGameTemplate`,
`FeatureShowcaseTemplate`, `BigIslandTemplate`, `TemplatePauseMenu`). Once skate is engine code these are ordinary
engine imports: the package changes, the dependency is allowed. `TemplatePauseMenu` loses `ControlHints.OPTION_ID`.

Templates (`src/main/kotlin/com/pafoid/skate/templates`, 19 files, 2,654 lines) are editor-time project generators
that use editor types (`Icons`, `EngineAssetCopier`, `VcsService`), with game logic in `.kts` resources. They stay
in the editor.

### 2.5 Tests

| Where | Files | Lines | Fate |
|---|---|---|---|
| `src/test/.../game/` minus `samples`, `ui` | 45 | 6,383 | to `src/test/.../engine/gameplay/skate` (and `ecs` for system tests) |
| `src/test/.../game/ui` | 5 | 710 | `SkateHudSystemTest`, `ControlHintsTest`, `BreathMeterHudTest`, `InteractionPromptHudTest` deleted; `PauseMenuParityTest` (263) kept without the hints option |
| `src/test/.../game/samples` | 34 | 5,729 | to `src/test/.../templates/showcase` |
| Other tests importing `game.*` | 65 | | import rewrite only |

### 2.6 Build

`gameJar` takes `sourceSets.main.output` (the root project = the editor) as well as the engine modules. This
worktree's (older) game jar holds 1,746 `editor` and 19 `templates` classes, 9.0 MB uncompressed, that no game runs.

## 3. How a game ships its own code (Q1, decided)

Both, with no JDK or Gradle on the user's machine (option C rejected):

- **Project code module**: a `Code/` folder of `.kt` files, compiled by the embedded Kotlin compiler the script
  host already ships, into the project's `GameModule` (its own components, systems, rules). Loaded in a child class
  loader for Play, reloaded on change, errors in the console like script errors; the export packs it as a jar
  (desktop) or dex (Android), as `PrecompiledScripts` does for scripts.
- **Script bindings for the engine hooks**: scripts can register component types, systems, action presets, item
  sets and game options, and read engine gameplay events (including skate's), through the same registries the
  engine uses.

```kotlin
// engine-runtime, package com.pafoid.skate.engine.modules (shape only; S8 fixes it)
interface GameModule {
    fun register()               // component types, action presets, item sets, options; idempotent
    fun install(engine: Engine)  // systems; idempotent per engine
    fun uninstall(engine: Engine) {}
}
```

One project has at most one module (its `Code/`). The built-in features, skate included, are not modules: they are
the engine. The S8 note covers the compile pipeline, class loading and hot reload, the hook list and its script
bindings (Kotlin script, Lua, TypeScript), export (desktop, Android dex), CLI/MCP parity (rule 15: build, check and
run the module headlessly as well as from the editor) and the guard that user code sees only the public engine API.
It is the path CrashBang! uses, so it is ordered before the game agent starts (phase 61 step 3).

## 4. Target layout

No new Gradle module; the module split of TLG-55/TLG-61 stays.

```
:engine-runtime   engine, incl. built-in skate:   engine/gameplay/skate/** (logic, input, net, prefabs)
                                                  engine/ecs/components/Skate*Component, engine/ecs/systems/Skate*System
                                                  engine/assets/prefab/PrefabCatalog (moved from game/prefabs)
                                                  engine/modules/GameModule (S8)
:engine-desktop   desktop backends + engine/launcher (was game/)
: (root)          editor + templates, incl. templates/showcase (Feature Showcase, was game/samples)
:tools:cli/:mcp   unchanged
:android          unchanged dependencies; no SkateGameplay call
```

Rules (guarded, §7):

- The engine imports no `.editor` or `.templates` and holds no sample or template content.
- No source file is in package `com.pafoid.skate.game` (it no longer exists).
- Editor and templates may import the engine, skate included; the engine never imports them.
- The game jar is the engine modules only (plus, after S8, the project's own module jar in the pack).

Skate as an engine feature means what swim means: its components appear in Add Component with tooltips and
help (existing guards: `ComponentInspectorCoverageGuardTest`, `TooltipKeysTest`, `HelpArticleCoverageTest`), the
Skater and Skateboard prefabs are in the prefab library, the systems idle without skaters, and a user doc page
explains how to add skating to any project. The `MainScene` of the Skate template showcases it.

## 5. Where the `SkateGameplay` calls go

| Today (`SkateGameplay`) | Becomes |
|---|---|
| `GameComponents.register { Skate*Component() }` | engine components: `Component.kt` type registry and serializer module, like `SwimComponent` |
| `ActionPresets.register(SkateActions...)` | engine default presets, beside the character presets |
| `ItemSets.register(SkateItems...)` | engine default item set (the items are already engine default assets) |
| `PredictionModels.register(SKATER...)` | engine default prediction models |
| skate systems, `SpotCameraSystem` for skaters | `Engine.initializeSystems`, ordered in `SystemOrdering` |
| `gameOptions`: control scheme | engine default option, shown only when the scene has a skater |
| `gameOptions`: control hints, `SkateHudSystem` | deleted |
| `Main.kt`, `HeadlessEditorSession`, `GameMain`, `EngineGame` calls | deleted |

`GameComponents` stays as the registry for game-defined components; after S8 its users are project modules and
scripts.

## 6. What moves where

| From | To | Slice |
|---|---|---|
| `SkateGameplay` and the four calls | engine defaults (§5) | S1 |
| `game/ui/**`, `spawnHud`, `hud` strings (EN/FR) of the skate HUD, HUD tests, `TemplatePauseMenu` hints option | deleted | S2 |
| `game/{player,input,net,skateboard,items}` | `engine/gameplay/skate/**`; components and systems to `engine/ecs/{components,systems}` | S3 |
| `game/prefabs` | `engine/assets/prefab` (catalog, `Floor`, `MaterialType`) and `engine/gameplay/skate/prefabs` (`Skater`, `Skateboard`, shapes) | S3 |
| their 45 test files | `src/test/.../engine/gameplay/skate`, `.../engine/ecs/systems` | S3 |
| `FeatureShowcase`, showcase `.kts` and its 34 tests | `templates/showcase` | S4 |
| Mixamo/Quaternius clip catalogs | `engine/assets/defaults/clips` | S4 |
| `engine-desktop/.../game/*` | `engine/launcher` | S5 |
| `gameJar` inputs | engine modules only | S5 |

S3 is a package move: scripted (pure `git mv` commit, then an import-rewrite commit), with a branch check against
the herd's open branches first, like `tools/herdr/module-split.py` did for TLG-61.

## 7. Guard

`EngineBoundaryGuardTest` (architecture package) replaces `EngineGameLayeringGuardTest` and
`TemplatesLayeringGuardTest` (and drops their stale `Animator.kt` entry). It lands first (S0) with today's offenders
in per-rule allowlists that may only shrink:

1. Engine sources (both modules) import no `com.pafoid.skate.editor.` or `.templates.` (allowlist empty;
   `RuntimeEditorIndependenceGuardTest` already covers the editor part, so rule 1 extends it to templates).
2. No main or test source declares `package com.pafoid.skate.game` (allowlist: today's `game/**` until S3 and S5).
3. Engine sources hold no sample or template content: no `FeatureShowcase`, `samples/` or `templates/` resource
   paths, no `Showcase` types (allowlist: `game/samples/**`, `PrefabsGenerator` until S4).
4. After S8: project modules and scripts reach the engine only through its public API (no `internal`, no
   `.editor.`); written in S8.

`ModuleLayoutGuardTest`'s stray-file check widens to `src/main/kotlin/com/pafoid/skate/game` in every module.

## 8. Migration slices

Each slice compiles and passes alone. Sizes are changed files, main + test.

| Slice | Owner (review) | What | Files | Deps |
|---|---|---|---|---|
| S0 | QA (TLG) | Boundary guard with allowlists (§7) | 4 | – |
| S1 | GPL (ECS; AND and EDT for the call sites) | Skate built in: §5; `SkateGameplay` and its four calls go; skate components in the editor type registry | ~20 | S0 |
| S2 | GPL (GUI) | Delete the skate HUD (§6); `TemplatePauseMenu` and its test | ~15 | S0 |
| S3 | TLG script, GPL (review) | Package move of skate into `engine/**` (§6), 45 tests, 65 import rewrites | ~90 moves + ~85 edits, two commits | S1, S2 |
| S4 | SMP (GPL) | Feature Showcase into `templates/showcase`, clip catalogs to engine defaults, `PrefabsGenerator` checked for sample content | ~42 | S0 |
| S5 | TLG (AND) | Launcher package; `gameJar` drops the editor; jar-diff before/after | ~12 | S0 |
| S6 | GPL (EDT) | Skate as a documented engine feature: user doc page, help articles, Add Component and prefab library check, control-scheme option only with a skater | ~10 | S3 |
| S7 | lead | GameEngine.md ownership (`GPL` owns `engine/gameplay/skate/**` and the skate components/systems; the `game/**` rows go; `SMP` owns `templates/**` incl. showcase), copilot-instructions architecture, agent files | 4 | S3, S4 |
| S8 | TLG + SCR | Design note: project `Code/` module and script bindings for the engine hooks (§3); its slices are filed from that note | note | S1 |

S1, S2, S4 and S5 can run in parallel after S0. S3 goes over the 50-file PR limit only through renames; it is its own
PR between rounds, like TLG-61's move. If the lead wants it smaller: S3a main, S3b tests.

Verification: each slice's `docs/testing/<ID>.md` names the scene and object to check (MainScene for skate, the
Feature Showcase otherwise). Agents may now launch the editor and the exported game on this machine, so S1 (skating
in editor Play and a desktop export), S2 (no HUD) and S5 (an export runs from the new jar) are checked in the real
editor and game as well as by unit tests.

## 9. Lines moved and removed

| | Lines | Note |
|---|---|---|
| Moved into engine packages (same module) | ~3,480 main, ~6,380 test | `game/**` minus `ui` and `samples` |
| Moved into editor templates | 2,125 main + 3 `.kts`, 5,729 test | Feature Showcase |
| Moved to engine defaults | 286 | clip catalogs |
| Renamed package | 500 | launcher |
| Removed, main | ~450 | HUD (321), `spawnHud` and HUD names (~55), `SkateGameplay` (75, net of ~20 engine lines), four calls, hints option |
| Removed, tests | ~450 | four HUD test classes, hints parts of `PauseMenuParityTest` |
| Removed, strings | ~120 | skate HUD and hint keys, EN + FR |
| Removed, guards | ~45 | two guards folded into one |
| Out of every game jar | ~1,750 editor classes, ~9 MB uncompressed | S5; re-measured with `module-split.py jar-diff` |

About 1,000 lines go and about 12,000 lines move. The phase-61 line reduction comes mostly from the linter and
dead-code tasks; this note's gains are the HUD, a smaller game jar and one way to switch features on.

## 10. Risks

| Risk | Mitigation |
|---|---|
| Skate systems always installed cost frame time in non-skate games | they query their components and return early; S1 adds a test that an empty scene's frame runs no skate work |
| Deleting the HUD also removes the swim breath meter and the interaction prompt display it drove (`BreathChanged`, `InteractionFocusChanged`) | the events stay; the Feature Showcase shows them with a script or UI binding (SMP follow-up, see §12) |
| The S3 package move conflicts with the herd's open branches | branch check first, lands between rounds |
| Saved scenes name `com.pafoid.skate.game.*` component classes | rule 8: no migration; default projects are regenerated from the templates |

## 11. Questions for the human

None open. Answers recorded (2026-12-14):

- **Q1:** a project `Code/` folder compiled into its own game module, plus script bindings for the same engine
  hooks; no JDK or Gradle needed (C rejected). → §3, S8.
- **Q2:** skate mechanics are a built-in engine feature, addable to any project; the skate HUD is deleted; MainScene
  stays the sample that showcases them. → §1, §4–§6.
- **Q3 (lead):** Skate stays the default New Project template until the samples overhaul.

## 12. Decisions for the lead (assumptions until overruled)

- Skate follows the swim layout (logic in `engine/gameplay/skate`, components and systems in `engine/ecs`) rather than
  one self-contained `engine/gameplay/skate/**` tree, so `Component.kt`, `SystemOrdering` and the guards treat it
  like every other feature.
- The breath meter and the interaction prompt go with the HUD (§10); if the human still wants them visible in the
  Feature Showcase, the lead files an SMP follow-up.
- The control-scheme game option stays (it configures skating input); the control-hints option goes with the HUD.
- `PrefabCatalog` keeps its enum: with skate in the engine, its entries are all engine content. User prefabs are
  `PrefabStore` assets, not catalog entries.
