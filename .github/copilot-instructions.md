# Copilot Instructions

Kotlin/JVM 17 game engine + editor ("Skate") using LWJGL (OpenGL, GLFW, OpenAL, Assimp, stb), Dear ImGui, JOML, and Bullet physics (libbulletjme). Windows-only natives (`natives-windows`).

## Build, run, test

- Build: `.\gradlew.bat build`
- Run editor: `.\gradlew.bat run` (main class `com.pafoid.skate.MainKt`)
- Standalone game fat jar: `build/libs/skate-game.jar` (main class `com.pafoid.skate.engine.launcher.GameMainKt`; the engine modules and their dependencies only, no editor classes or libraries), which the editor's export copies. It is built **with the editor**, so exports never ship stale game code:
  - `run`, and `assemble`/`build`, depend on `gameJar`; `test` does not. `testGameJar` (agents: `tools/herdr/build.sh gamejar`; CI's assemble job) packs the three jars and tests them (tag `gamejar`): service files of one name are merged and lose no provider, and each jar runs a `.ts` script.
  - IntelliJ's shared run configuration `PAFSK8` (`.idea/runConfigurations/`) runs Make, then the Gradle task `gameJar` before launching. A custom editor run configuration needs the same before-launch Gradle task.
  - It is incremental. Dependencies are packed once into `build/tmp/gameLibs/skate-game-libs.jar`, which is redone only when `:engine-desktop`'s runtime classpath changes. `gameJar` then compresses only the engine classes and copies the dependency entries raw. Cost: about 0.1 s when nothing changed, about 0.7 s after a code change, about 20 s cold.
  - `.\gradlew.bat gameJar` still works alone. `tools/scripts/verify-game-jar.sh` checks end to end that a game code change reaches an export. The export still refuses to start when no game jar exists, and warns when the jar is older than the editor build (AST-11 safety net).
- Android export template: `build/libs/skate-player.apk`, the `:android` player's unsigned release APK, which an Android export (`ApkAssembler`) patches, aligns and signs per game. `tools/herdr/build.sh android template` builds it (`:android:playerTemplate`; `:android` exists only with `-Pskate.android=true`, so a normal build has no template). The editor and CLI distributions (`installDist`) ship it in `lib/`. The export finds it like the game jars (`GameJarLocator.locate(GameJarLocator.ANDROID_TEMPLATE_NAME)`): beside the editor's jar (`lib/` installed, the root `build/libs` in a dev run, including `gradlew :tools:cli:run`), then beside the configured game jar, then beside `-Dskate.gameJar`. It is stale when older than the editor build, as the game jar is.
- Unit tests: `.\gradlew.bat test` (JUnit 5, mockk, kotlinx-coroutines-test). Runs in parallel forks (half the cores) and prints failures only; output is in `build/reports/tests/test` and `build/test-results/test`. Tests must not share files, temp dirs or static state across classes.
- GPU tests: `.\gradlew.bat testGpu` runs the tests tagged `gpu` (`@GpuTest`: a real OpenGL/Vulkan context) in one serial fork; `test` excludes them, `check` and CI run both.
- Coverage (opt-in): `.\gradlew.bat test testGpu jacocoTestReport` (or `-Pskate.coverage`); report in `build/reports/jacoco/test`. Plain `test` runs without the jacoco agent.
- Single class: `.\gradlew.bat :test --tests "com.pafoid.skate.architecture.UiMutationPipelineGuardTest"`
- Single method: `.\gradlew.bat :test --tests "com.pafoid.skate.architecture.EngineLayeringGuardTest.EngineLayering_SceneDoesNotConstructBulletPhysicsDirectly"`
- Tests live in the module of the code they test (TLG-106, moving slice by slice): `engine-runtime/src/test` for runtime code, `engine-desktop/src/test` for the desktop backends, root `src/test` for the editor, templates and engine tests that need them. Packages and `--tests` patterns are the same everywhere; `tools/herdr/build.sh test --tests P` runs every module holding P (`:test` alone runs only root's).
- Lint: `.\gradlew.bat detekt` (agents: `tools/herdr/build.sh check --tests P` before the commit, which runs their tests, the changed modules' lint and the guards as one job; `tools/herdr/build.sh lint` alone, one module with `--module M`) runs detekt with ktlint's rules (detekt-formatting) on every JVM module's main and test sources; it is part of `check` and has its own CI job. Rules: `config/detekt/detekt.yml`. Reports: `build/reports/detekt` per module. `tools/herdr/build.sh lint --baseline` runs `detektBaseline` in every project (rewrites the baselines; see the Lint rule below for who may).

## Architecture

Modules (TLG-85): `engine-runtime` (the engine API games use), `engine-desktop` (desktop backends, launcher), the root module (`src/main/kotlin/com/pafoid/skate/`: editor, templates, app). Package roots below are under `com/pafoid/skate/` in each.

- `engine/` – runtime: `core` (Engine, Window, JobSystem, EventSystem), `ecs` (Scene, GameObject, SceneManager, components, systems), `assets` (loaders, serialization), `render` (render graph, renderer passes; GLSL in `assets/Shaders`), `physics3d`, `audio`, `input`.
- `editor/` – ImGui editor built on the engine: `commands`, `systems` (UndoRedoManager), `ui` (windows, menus, handlers, service), `imgui`, `project`, `search`, `gizmos`, `settings`.
- `engine/gameplay/` – reusable gameplay features (character, camera, items, traversal, ...), incl. `engine/gameplay/skate` (skateboarding as an engine feature).
- `templates/` – game templates and the Feature Showcase (`templates/showcase`).
- `app/` – application/screen wiring.

## Key conventions (enforced by tests in `src/test/.../architecture/`)

- **Engine must not depend on editor**: `InputSystem.kt`, `AudioSystem.kt`, `SceneManager.kt` must not import `com.pafoid.skate.editor.*`.
- **Python only where GameEngine.md rule 16 allows it** (Blender/MediaPipe resources, `tools/herdr`, `.github/workflows`, generators in `tools/scripts/` or fixture folders); everything the engine, editor, CLI/MCP or Gradle build runs is Kotlin.
- **`docs/ai-kit` is generated** from `src/main/resources/templates/ai`: edit the source, never the copy, and name `AiKitSyncTest` and `AiKitProseTest` in your check. A generated document that loses lines means its source was missed. After a test has written a document again, commit it and run that test once more: `DONE` cites a green run. Every example command in the kit must run on a new project.
- **Physics via factory**: `Scene.kt` must not import or construct `BulletPhysics3D`; use `Physics3DFactory`.
- **UI mutation pipeline**: UI entry points (`editor/search/providers`, `editor/ui/windows`, `editor/ui/menus`, `editor/imgui`) must not call `.executeCommand(` or project mutations directly. Mutations are `Command` classes (`editor/commands`: `execute`, `undo`, `getTargetName`; `opKind` is `EDIT` (undoable) unless overridden with `FILE` (no undo step) or `ASYNC` (with `getCompletionJob`); a command that can fail overrides `wasSuccessful`/`getFailureReason`, and `errorTitleKey` for an error dialog) dispatched via the service layer (`editor/ui/service`) to `UndoRedoManager.executeCommand`. Add command tests in `src/test/.../editor/commands`.
- **Strings**: no hardcoded UI text; use `StringManager` keys. Tables live in per-area files so parallel work does not collide: `src/main/resources/editor/strings/<area>.properties` plus `<area>_fr.properties` (editor), and `assets/Data/strings/game/` (runtime/game UI, also merged by the editor). Every key lives in exactly one area file and must have a French entry in the matching `_fr` file with the same placeholders; `StringTablesTest` enforces this. Every key the editor code references (calls, prefixing helpers, `*Key` literals, key-typed enums and constructors) must exist in `src/main/resources/editor/strings`; `EditorStringKeysTest` enforces this. Files are UTF-8; area names must not end in `_xx` (reserved for locales). Add keys to your domain's file:

  | File (`assets/strings/…`) | Owner | Keys |
  |---|---|---|
  | `editor/core` | EDT | menus, windows, dialogs, settings, hierarchy, viewport, console, search, project wizard |
  | `editor/components` | owner of the component (ECS by default) | `component.<Type>.*` inspector labels |
  | `editor/render` | REN | environment, lighting, day/night, render graph, post-process, `material.*` |
  | `editor/physics` | PHY | physics tuner |
  | `editor/audio` | AUD | audio inspector, mixer |
  | `editor/input` | INP | input testing, key bindings, dead zones, input system |
  | `editor/animation` | ANI | animator, animation system, bone tree |
  | `editor/gameui` | GUI | `ui.*` UI inspector and Create UI menu |
  | `editor/gameplay` | GPL | `prefab.*`, prefab library, player, tricks |
  | `editor/scripting` | SCR | script editor |
  | `game/hud` (in `assets/Data/strings/`) | GPL / GUI | HUD, pause menu, tricks, stance, `ui.default.*` |
  | `game/showcase` (in `assets/Data/strings/`) | SMP | `showcase.*` Feature Showcase overlay |

  A new area is a new `<area>.properties` + `<area>_fr.properties` pair in the same folder; it is picked up automatically.
- **Hardcoded UI text** (EDT-06): never pass string literals with words to ImGui/MImGui text calls; use keys (unit suffixes like `ms` are fine). Every command needs a `command.<CommandClass>` key, or its own `labelKey`/`labelArgs` (shown in Command History via `CommandNames`).
- **Tooltips** (EDT-05): wrap buttons/menu items as `strings.tipped(ImGui.button(strings.label(key)), key)` and add `<key>.tooltip` (EN+FR) next to the label (`tippedWith(..., tooltipKey)` for icon-only controls). Every `component.<Type>.<field>` and `ui.inspector.*` label needs a `.tooltip` sibling (shown by the generic inspectors).
- **ImGui IDs** (EDT-38): windows, tabs, tree nodes, collapsing headers, menus, popups, child windows, tables and combos are identified by their label, so a translated label needs a stable ID: `stringManager.label("key")` / `EditorWindow.title(...)` (`text###key`). `text##id` is not enough, because ImGui still hashes the translated text. `ImGuiStableIdGuardTest` enforces this.
- **Tests** (GameEngine.md rule 5): test logic that can go wrong and fixed bugs, nothing trivial (defaults, labels, options, constants, wrappers); no new guard test unless the lead asks.
- **Comments** (GameEngine.md rule 13): the only acceptable comments are KDoc on public API in `engine-runtime`/`engine-desktop`; no inline `//` or block comments elsewhere (`CommentRulesGuardTest` ratchets per file against `config/comment-baseline.txt`, which may only shrink). Write none by default. Never put task IDs or design-note sections (`REN-12`, `GPL-40e`, `§4.2`) in comments or KDoc (they belong in the commit message), and never write banners (`// ---`), commented-out code, narrating comments, or KDoc that restates the name and type. Keep a comment only for a non-obvious *why* (an invariant, an ordering constraint, a native/API quirk, a unit the name cannot carry). When you edit a file, delete its unnecessary comments in the same change. `tools/herdr/comment-scan.sh <PREFIX>` lists your domain's comments; the comment guard test fails the build on task IDs, banners and commented-out code.
- **No `!!`** (GameEngine.md rule 14(h)): never write a non-null assertion, in main or test code; use `?.let`, `?:`, `requireNotNull`/`checkNotNull` with a message, or a non-null type. `NonNullAssertionGuardTest` ratchets per file against `config/non-null-assertion-baseline.txt`, which may only shrink (lower a file's count by hand when you remove one).
- **Lint** (detekt + ktlint): new code adds no finding. Each module's `detekt-baseline.xml` lists the findings older than the linters; it matches a finding by rule and code text (a line, or a declaration's signature), so a line you write or change that has a finding usually fails the build even when the old line was listed: fix it. Never regenerate a baseline (`detektBaseline`) to make your change pass, and never add rules to it by hand; turning a rule off or changing its threshold in `config/detekt/detekt.yml` is a QA change. Suppress one finding only with `@Suppress("RuleId")`; the reason goes in the commit message, not in a comment (rule 13).
- Test names follow `Area_Behavior` style (e.g. `EngineLayering_...`).
- Backlog: the `issues` CLI (`.issues/`, one file per task, IDs like `REN-01`): `issues show REN-01`, `issues ready REN`, `issues search text`. Never read `.issues/` or `docs/backlog-archive.md` whole. `GameEngine.md` holds the rules, ownership map and domain goals. `docs/roadmap.md` is the older high-level list.
- Domain agents: `.github/agents/*.agent.md` (OpenCode copies in `.opencode/agents/` via `tools/herdr/sync-agents.sh`). Run the herd with `tools/herdr/herd.sh`; see `tools/herdr/README.md`.

## Code navigation (graphify)

- A code graph of master is at `graphify-out/` (built by `tools/herdr/graph.sh`). Before grepping or reading many files, run `graphify explain "Symbol"` (definition, callers, references), `graphify affected "Symbol"` (impact of a change) or `graphify path "A" "B"`, then read only the lines it names. It reflects master, not your branch's edits. Only the lead rebuilds it (`tools/herdr/graph.sh update`); agents never run `graphify update/extract/watch`.
