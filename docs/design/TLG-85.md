# TLG-85: Engine/game separation

Status: **draft, awaiting approval** (lead, and the human for §11). Author: skate-tooling, 2026-12-14.
Context: docs/plans/phase-61.md step 1; owner goals 2026-12-14 ("the separation between the engine and the game
needs to be rethought"; CrashBang! is built later by a game-developer agent using only what an engine user gets).
Measured on master `cdafbc197` with `graphify explain`, import scans and `wc -l`. Line counts are physical lines.

## 1. Summary

The skateboarding game is not a game built on the engine; it is part of the engine. It sits in the `:engine-runtime`
module (`com.pafoid.skate.game.*`, 38 files, 3,805 lines, plus a 2,411-line `game/samples`), and the editor, the
headless CLI/MCP session, the desktop game and the Android player all call `SkateGameplay.register()/install()`
unconditionally. Every exported game (Tetris, Marble Run, ...) therefore runs the skate systems and HUD, and every
game jar also carries the editor's classes. A user project can only add per-entity scripts; it cannot add components,
systems or a game module, so it has none of the extension points the skate game uses.

Proposal:

1. An engine SPI, `GameModule` (`id`, `register()`, `install(engine)`), discovered with `java.util.ServiceLoader`
   (the pattern `AudioDevice`, `InputBackend` and `PlatformDecoders` already use). A project lists the modules it uses
   (`Project.gameModules`); the editor, CLI/MCP, desktop game and Android player activate only those.
2. `SkateGameplay` becomes the first `GameModule`, and the skate code moves to a new Gradle module `:games:skate`
   that depends on `:engine-runtime` only. The editor and tools load it at runtime (`runtimeOnly`), never import it.
3. The engine stops naming game content: the prefab catalog becomes a registry keyed by string ids, the skate scene
   content and assets move with the game, and the editor and templates reach skate content by id only.
4. User code (§3) uses the same SPI, so the skate game is the proof that a game can be built from outside the engine.
   How user code is compiled and shipped is question Q1.
5. A boundary guard (§7) lands first, with today's offenders as a shrinking allowlist, so nothing new crosses the line
   while the slices run.

## 2. Inventory

### 2.1 Game code inside the engine modules

| Where | Files | Lines | What |
|---|---|---|---|
| `engine-runtime/.../game/player` | 15 | 1,868 | skate state machine, tricks, combos, surfaces, landing look, `SkateGameplay` |
| `game/input` | 7 | 703 | trick control schemes, flick recognizer, skate actions and intent |
| `game/prefabs` | 7 | 669 | `PrefabCatalog`/`PrefabType`/`MaterialType` (skate and generic entries mixed in one enum), `Skater`, `Skateboard`, skatepark shapes, `Floor` |
| `game/ui` | 3 | 321 | skate HUD, control hints, HUD object names |
| `game/net` | 2 | 181 | skater prediction model |
| `game/skateboard`, `game/items` | 4 | 63 | stance, board controller, skate item set |
| **Skate game total** | **38** | **3,805** | |
| `game/samples` | 4 | 2,411 | `FeatureShowcase` (2,125, editor-time scene builder) and Mixamo/Quaternius clip catalogs (286) |
| `engine-runtime/src/main/resources/samples/showcase` | 3 `.kts` | | showcase scripts |

### 2.2 Skate code inside `engine/` packages

| File | What | Proposed |
|---|---|---|
| `engine/assets/prefab/PrefabsGenerator.kt` (519 lines for the package) | imports 9 game types; spawns skater, board, skatepark, camera spots; the last entry of `EngineGameLayeringGuardTest`'s legacy list | generic spawns stay; skate spawns and the MainScene content move to `:games:skate` (`SkateScenes`) |
| `engine/assets/defaults/EngineDefaults.kt`, `engine/assets/Assets.kt` | `SKATEBOARD`, `SKATE_JACKET`, `SKATE_RIDING`, `SKATER_CONTROLLER`, `SKATER_CHARACTER` | move with the game, with its asset files (`assets/Models/skateboard.obj` 630 KB, `skate_jacket.glb` 498 KB, `skate riding.fbx`, `skater.controller.json`, `skater.character.json`); needs a module asset namespace (slice S5b) |
| `engine/animation/ik/IkPresets.kt` | `SKATER` preset | move to the module (registered preset) |
| `engine/events/GameplayEvents.kt` | `TrickCompleted` | move to the module |
| `engine/gameplay/ik/DeckFeet.kt`, `PushStride.kt` (135), deck/push part of `FootIkSystem` (51 of 241 lines), `FootIkComponent` | feet on a ridden board, push stride | **stay**: riding a deck is generic (snowboard, scooter, CrashBang!'s GT racer). Only the names get checked against the guard's word list |
| `engine/gameplay/**` (6,160 lines: locomotion, AI, swim, traversal, combat, items, navigation, camera) | generic | stay |

Names such as `SkateScript` or `SkateEngine` are the engine's brand, not the game; the guard word list (§7) does
not match `Skate` alone.

### 2.3 Engine code inside game packages

| Where | Lines | Proposed |
|---|---|---|
| `engine-desktop/.../game/` (`GameMain`, `GameLoop`, `GameView`, `GameStartup`, `GameGraphics`, `GameBin`) | 500 | the engine's desktop game launcher; moves to package `com.pafoid.skate.engine.launcher` (Main-Class of `gameJar`, `runGame`, the Android player imports `GameLoop`/`GameView`) |

Nothing in `game/**` is generic engine code waiting to be promoted: `FlickRecognizer` (stick gesture) and
`ControlSchemes` are only used by the skate game and stay with it. `Floor` and the generic prefab entries (lights,
crate, barrel, trigger volume, spawn point) and `MaterialType` (surface presets) go to the engine's prefab registry.

### 2.4 Who loads the game

`SkateGameplay.register()`/`install()` is called unconditionally from four places:

- `src/main/kotlin/com/pafoid/skate/Main.kt` (editor)
- `editor/operations/HeadlessEditorSession.kt` (CLI and MCP)
- `engine-desktop/.../game/GameMain.kt` (every desktop export)
- `android/.../android/game/EngineGame.kt` (every Android export)

What it uses are extension points the engine already has: `GameComponents.register`, `ActionPresets.register`,
`ItemSets.register`, `PredictionModels.register`, `engine.gameOptions.register`, `systemManager.addSystem`,
`RespawnSystem.addParticipant`. A `GameModule` is these calls behind one interface.

### 2.5 Editor and tools importing game code

19 editor/template files import `com.pafoid.skate.game.*`:

- Prefab catalog (`PrefabType`, `PrefabCatalog`, `MaterialType`, `PrefabEntry`; 9 imports each of the first two):
  `SpawnPrefabCommand`, `PrefabData`, `ViewportAction`, `ViewportActionHandler`, `ViewportContextMenu`, `PrefabOps`,
  `ActionSearchProvider`, `AssetSearchProvider`, `PrefabsTab`, `PrefabThumbnailMaterial`.
- Skate state: `SkateStateInspector` (33 lines), `Component.kt` (inspector dispatch and type list),
  `InspectorEditTracker`.
- Loading: `Main.kt`, `HeadlessEditorSession`.
- Templates: `SkateGameTemplate`, `FeatureShowcaseTemplate` (calls `FeatureShowcase.populate`), `BigIslandTemplate`
  (prefab types), `TemplatePauseMenu` (`SkateControls.OPTION_ID`, `ControlHints.OPTION_ID`).
- `ProjectWizard`, `TemplateRegistry` name `SkateGameTemplate` (the default template).

`tools/cli` and `tools/mcp` import no game code; they get it through `HeadlessEditorSession`.

### 2.6 Templates

`src/main/kotlin/com/pafoid/skate/templates` (19 files, 2,654 lines) are editor-time project generators: Kotlin
scene builders plus `.kts` game logic in `src/main/resources/templates/*`. They use editor types (`Icons`,
`EngineAssetCopier`, `VcsService`, `ProjectWizard`), so they belong to the editor, not to a runtime module. Their game
logic is already user-side code (scripts). Only the skate template and the Feature Showcase reach into game code.

### 2.7 Tests

| Where | Files | Lines |
|---|---|---|
| `src/test/.../game/` minus `samples` | 50 | 7,093 |
| `src/test/.../game/samples` | 34 | 5,729 |
| Other tests importing `game.*` (skate content as a fixture) | 65 | render 20, ecs 10, editor 21, templates 4, physics/animation 6, cli/mcp 4, other |

### 2.8 Build

`gameJar` takes `sourceSets.main.output` (the root project, which is the editor) plus the two engine modules. The
game jar in this worktree (an older build) holds 1,746 `editor` classes (9.0 MB uncompressed) and 19 `templates`
classes next to 148 `game` and 2,385 `engine` classes. Exported games never run editor code; it ships anyway.

## 3. How a user project ships its own code

Today: per-entity scripts (`.kts`, Lua, TypeScript) implementing `Script` (`onCreate/onUpdate/onFixedUpdate/
onDestroy`). Kotlin scripts are compiled at export (`KotlinScriptCooker`, `PrecompiledScripts`: a jar on desktop, dex
on Android). A script cannot register a component type, a system, an input action preset, an item set, a prediction
model or a game option, which is everything a real game (the skate game, CrashBang!'s snowballs, GT stealing,
leaderboard, unlocks) needs.

| Option | What | Cost | Fit |
|---|---|---|---|
| **A. Scripts + project code modules** (recommended) | A project gets a `Code/` folder of `.kt` files. One class implements `GameModule`; the rest are components, systems, anything. The editor compiles it with the embedded Kotlin compiler it already ships (the script host's `kotlin-scripting-compiler-embeddable`), loads it in a child class loader for Play, reports errors in the console like script errors, and the export packs the jar (dex on Android, as precompiled scripts are). Scripts stay for per-entity behaviour | One TLG+SCR design note and 3–4 slices; reuses the script cooker and pack format | Same SPI as `:games:skate`, so the in-repo game proves it. A game agent can write CrashBang! as a project, with no engine source |
| B. Scripts only, wider script API | Add `registerComponent`/`registerSystem` to the script API | Smaller at first; every new engine hook needs a script binding; components declared in scripts need a reflective serializer | The skate game could not be rewritten this way without a large script API; two ways of writing game code |
| C. Gradle project per game | A user project is a Gradle build against engine artifacts published to a Maven repo | Publishing, versioning, a JDK and Gradle on the user's machine; the editor must drive an external build | Closest to "real" engines with C# projects, but heavy for the current users and the herd |

Option A or B is question Q1. The in-repo split (§4–§6, slices S0–S7) is the same under A and B; only S8 differs.

## 4. Target module layout

```
:engine-runtime   engine only (every platform). Never names a game.        package com.pafoid.skate.engine.*
:engine-desktop   desktop backends + the game launcher.                    + com.pafoid.skate.engine.launcher
:games:skate      the skateboarding game: one GameModule, its assets,       com.pafoid.skate.game.* (kept)
                  its tests. Depends on :engine-runtime only.
: (root)          editor + templates (incl. Feature Showcase).              com.pafoid.skate.editor.*, .templates.*
                  implementation(:engine-desktop), runtimeOnly(:games:skate)
:tools:cli/:mcp   unchanged (depend on root; get :games:skate at runtime)
:android          implementation(:engine-runtime), runtimeOnly(:games:skate)
```

Dependency rules (compile-enforced once S6 lands; guard-enforced before):

- `:engine-*` import no `com.pafoid.skate.game`, `.templates` or `.editor`.
- Editor, tools and templates import no `com.pafoid.skate.game`: they reach game content through engine registries
  (prefab ids, item set ids, option ids, component registry) and `GameModule` discovery.
- `:games:skate` imports no `.editor` or `.templates`.
- The game jar is the engine modules plus the game modules; the root project's classes are not in it.

The package `com.pafoid.skate.game` keeps its name (no rename churn); it now means "the skate game". No second
in-repo game is planned (CrashBang! is a separate repo), so a `games/` folder with one module is cheap to keep.

A separate `:samples` module was considered for the templates and the Feature Showcase and rejected: templates use
editor types (§2.6), so the module would depend on the editor and be loaded back into it, a project cycle IntelliJ
handles badly. The Feature Showcase is an editor-time scene builder and moves next to the other templates.

## 5. `GameModule`

```kotlin
// engine-runtime, package com.pafoid.skate.engine.modules
interface GameModule {
    val id: String                 // "skate"
    fun register()                 // components, presets, item sets, prediction models, prefabs; idempotent
    fun install(engine: Engine)    // systems, game options; idempotent per engine
    fun uninstall(engine: Engine) {}
}
object GameModules {
    fun discover(loader: ClassLoader): List<GameModule>          // ServiceLoader
    fun activate(engine: Engine, ids: List<String>)              // register + install the listed ones
}
```

- `Project.gameModules: List<String>`; the skate template writes `["skate"]`, others `[]`. No migration (rule 8): an
  old skate project re-created from the template gets the field.
- Editor: registers every discovered module (the serializer and the Add Component menu must know their components),
  installs the open project's modules, uninstalls them on project switch. CLI/MCP: the same in
  `HeadlessEditorSession`. Desktop and Android players: register and install the pack's project modules.
- An unknown id in `gameModules` is an error in the console and the export validator, not a crash.
- Game components keep using `GameComponents`; the generic inspector shows them (`SkateStateInspector` goes, §6).

## 6. What moves where

| From | To | Slice |
|---|---|---|
| Four `SkateGameplay` call sites | `GameModules.activate`; `SkateGameplay : GameModule` with a `META-INF/services` entry | S1 |
| `PrefabCatalog`, `PrefabType`, `PrefabCategory`, `PrefabEntry`, `MaterialType`, `Floor` | engine `PrefabRegistry` (string ids, categories as strings), generic entries registered by the engine; skate entries (`skate.skater`, `skate.board`, `skate.rail`, ...) by the skate module | S2 |
| `PrefabsGenerator` skate spawns, MainScene content | `:games:skate` `SkateScenes` | S2 |
| Editor prefab users (10 files, §2.5) | registry lookups by id | S2 |
| `SkateStateInspector`, `Component.kt`/`InspectorEditTracker` skate entries, `ProjectWizard` mapping | generic inspector; template's own folder name | S3 |
| `FeatureShowcase` | `src/main/kotlin/.../templates/showcase/` and its `.kts` resources | S4 |
| Mixamo/Quaternius clip catalogs | engine asset defaults (`engine/assets/defaults/clips`), used by `Skater` and the showcase | S4 |
| Templates' skate references (`SkateGameTemplate`, `BigIslandTemplate`, `TemplatePauseMenu`) | prefab ids, option ids the module registers | S4 |
| `IkPresets.SKATER`, `TrickCompleted`, skate constants in `EngineDefaults`/`Assets` | `:games:skate` | S5a |
| Skate asset files | `games/skate/src/main/resources`, addressed through a module asset namespace (`skate:Models/skateboard.obj`, resolved through the module's class loader like `engine:`) | S5b |
| `game/**` (38 files) and its 50 test files | `games/skate/src/{main,test}` by pure `git mv` | S6 |
| 65 other tests using skate as a fixture | generic fixtures, or into `games/skate/src/test` when they test skate behaviour | S6 (owners per test package) |
| `engine-desktop/.../game/*` launcher | `com.pafoid.skate.engine.launcher` | S6 |
| `gameJar` inputs | engine modules + game modules; drop `sourceSets.main.output` | S6 |

## 7. Guard

`EngineGameBoundaryGuardTest` (architecture package) replaces `EngineGameLayeringGuardTest` and
`TemplatesLayeringGuardTest`. Lands first (S0) with today's offenders in per-rule allowlists that may only shrink:

1. `engine/**` (both engine modules) imports no `com.pafoid.skate.game.`, `.templates.` or `.editor.`.
2. Editor, templates and tools main sources import no `com.pafoid.skate.game.` (allowlist: the 19 files of §2.5).
3. `games/**` imports no `.editor.` or `.templates.`.
4. Engine sources contain none of the skate words `Skater`, `Skateboard`, `Trick`, `Kickflip`, `Ollie`, `Grind`,
   `Stance`, `Skatepark` in identifiers or `engine:` asset paths (comments and strings stripped, as
   `KotlinSourceScan` does). `Skate` alone is the engine's name and is not matched.
5. Every `GameModule` implementation has a `META-INF/services` entry, and every module id used by a template exists.

After S6 rules 1–3 are also compile errors; the guard stays for the stray-file case `ModuleLayoutGuardTest` covers
and for rule 4–5.

## 8. Migration slices

Each slice compiles and passes alone; S0–S5 change no module layout. Sizes in changed files (main + test).

| Slice | Owner (review) | What | Files | Deps |
|---|---|---|---|---|
| S0 | QA (TLG) | Boundary guard with allowlists (§7) | 3 | – |
| S1 | TLG (ECS, AND, GPL) | `GameModule` SPI, `GameModules`, `Project.gameModules`, services file; the four call sites; templates write the field | ~14 | S0 |
| S2 | GPL (EDT) | `PrefabRegistry` by id; skate prefabs and `SkateScenes` into the game; editor prefab users; the last engine→game import goes | ~35 | S1 |
| S3 | EDT | Editor stops importing game code (inspector, component lists, wizard) | ~8 | S1 |
| S4 | SMP (GPL) | Feature Showcase into templates; clip catalogs to engine defaults; templates use ids | ~20 | S2 |
| S5a | GPL (ANI) | `SKATER` IK preset, `TrickCompleted`, skate asset constants out of the engine | ~10 | S2 |
| S5b | AST (GPL) | Module asset namespace; skate assets move with the game | ~15 + assets | S5a |
| S6 | TLG (QA, lead) | `:games:skate` Gradle module: `git mv` main and tests (scripted like `module-split.py`, with `check-branches` for the herd), launcher package, `gameJar` inputs, root/android `runtimeOnly`, builder `--module games:skate`, 65 fixture tests (owners per package review) | pure moves ~90 + ~75 edits | S1–S5 |
| S7 | lead | GameEngine.md ownership map (`GPL` owns `games/skate/**`; `SMP` owns `templates/**` incl. showcase), copilot-instructions architecture section, agent files | 4 | S6 |
| S8 | TLG + SCR | Q1 = A: design note for project code modules (`Code/`, compile, Play class loader, hot reload, export jar/dex, error reporting, CLI/MCP parity) | note | S1 |
| S9 | TLG (AST) | Per-module jars: the export packs only the project's modules, so a Tetris export carries no skate classes or assets | ~10 | S6, S8 |

S6 is over the 50-file PR limit only through pure renames; it goes as its own PR like TLG-61's move commit, with the
edits in a second commit. If the lead wants it smaller: S6a main sources, S6b tests.

## 9. Lines moved and removed

| | Lines | Note |
|---|---|---|
| Moved out of `:engine-runtime` (skate game) | 3,805 main + ~300 from `engine/` (S2, S5a) | to `:games:skate` |
| Moved from `:engine-runtime` into the editor's templates | 2,411 | Feature Showcase and clip catalogs (catalogs back to engine defaults) |
| Moved tests | 7,093 | to `games/skate/src/test` |
| Renamed package | 500 | launcher |
| Removed | ~250–350 | `SkateStateInspector` (33), its registrations, four call sites, enum `when`s replaced by registry lookups (~100), two guards folded into one (~45), the stale `Animator.kt` legacy entry |
| Out of every game jar | ~1,750 editor classes, ~9 MB uncompressed | S6; re-measure with `module-split.py jar-diff` |
| Out of non-skate game jars | 148 game classes (~760 KB uncompressed) + ~1.1 MB skate assets | S9 |

The separation moves about 7,000 main and 7,000 test lines and deletes only a few hundred. The phase-61 line
reduction comes from the linter and dead-code tasks; this one makes the engine usable for a game it does not ship.

## 10. Risks

| Risk | Mitigation |
|---|---|
| The editor or an export runs without the skate module and a skate project loads with unknown component types | `gameModules` checked on open and in the export validator; serializer error names the missing module |
| `ServiceLoader` misses a module in the fat jar (services files from two modules overwrite each other) | `gameJar` merges `META-INF/services` files; a test reads the built jar's services entry |
| The herd's branches touch `game/**` while S6 moves it | S6 runs `check-branches` first and lands between rounds, as TLG-61 did |
| Android: `runtimeOnly` modules and ServiceLoader under R8 | keep rules for `GameModule` implementations; AND reviews S1 and S6 |
| Human testing loses MainScene | `SkateScenes` keeps generating it for the skate template; default template per Q3 |

## 11. Questions for the human

**Q1. How does a game made with Skate ship its own code?**
- (a) **Recommended:** scripts for per-entity behaviour, plus a `Code/` folder of Kotlin files the editor compiles
  into the project's own game module (components, systems, rules). Same mechanism as the built-in skate game, works
  for CrashBang! without touching engine source, exports to desktop and Android.
- (b) Scripts only, with a larger script API (register components and systems from scripts).
- (c) Each game is its own Gradle project against published engine libraries (needs a JDK and Gradle on the user's
  machine).

**Q2. What is the skateboarding game after the split?**
- (a) **Recommended:** a game module in this repo (`games/skate`), offered as the "Skate" template; a project that
  doesn't use it doesn't load or ship it.
- (b) A separate repo, like CrashBang!, built only with what engine users get.
- (c) It stays built into the engine (no split).

**Q3. Which template does New Project select by default?**
- (a) **Recommended:** keep Skate as the default until the samples overhaul (phase 61 step 4) decides; your testing
  workflow (MainScene + Feature Showcase) doesn't change.
- (b) Feature Showcase.
- (c) Empty.

## 12. Assumptions (lead may overrule)

- `DeckFeet`/`PushStride` stay in the engine as generic deck riding (CrashBang!'s GT racer can use them).
- The package `com.pafoid.skate.game` is kept for the skate game; only the launcher leaves it.
- The Feature Showcase keeps its skater player and reaches it by prefab id (no compile dependency); replacing it
  with a generic character is a samples-overhaul decision.
- Tests of `:games:skate` run with `build.sh test --module games:skate`; the root `:test` keeps the rest.
