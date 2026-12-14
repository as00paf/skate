# TLG-61: move to `:engine-runtime` / `:engine-desktop` (TLG-12 slice 2b)

Status: **design, awaiting the lead's approval.** No source file has moved. Author: skate-tooling, 2026-12-13.
Parent: docs/design/TLG-55.md §2 (2b) and §3 (Q1 a, Q2 a: the root stays the editor, Q3 a: real directories).
Measured on master `ecf224069` (merged into agents/tooling as `0131eedf5`).

The lead's constraints (2026-12-13): ten agents are editing `engine/` and `editor/` now, so the move must be a
scripted step that can be re-run on a fresh master in a quiet window. Everything that does not move a file lands
earlier, in normal rounds.

## 1. What goes where

Sources keep their package and their path under `com/pafoid/skate/`. Only the source root changes:

| Root | Holds |
|---|---|
| `src/main/kotlin` (root project = editor, unchanged) | `editor/**`, `templates/**`, `Main.kt` |
| `engine-runtime/src/main/kotlin` | `engine/**` and `game/**` minus the desktop set: **930 files** |
| `engine-desktop/src/main/kotlin` | the desktop set below: **51 files** |

The desktop set is chosen by each file's **final home**, not by what it reaches today (see §1.2):

- `engine/render/rhi/opengl/**` and `engine/render/rhi/vulkan/**` (the GL and Vulkan backends), **except**
  `GlslToVulkan.kt`. That file is a pure-Kotlin GLSL rewriter that `ShaderLoader` calls. It goes to runtime and keeps
  its package. REN may rename the package later;
- the desktop side of the platform seams (`DESKTOP_IMPLEMENTATIONS` in `RuntimeDesktopApiGuardTest`):
  `platform/memory/LwjglNativeAllocator.kt`, `core/DesktopPlatformHost.kt`, `core/GlContextHints.kt`,
  `core/Window.kt`, `core/WindowController.kt`, `input/glfw/**`, `audio/LwjglAudioDevice.kt`,
  `assets/decode/desktop/**`;
- the desktop-only tools: `utils/ScreenshotUtils.kt`, `utils/testing/FrameCapture.kt`,
  `utils/testing/VisualAssertion.kt`;
- Steam: `platform/SteamPlatformServices.kt` and `platform/SteamPeerNetwork.kt`. GraalJS:
  `scripting/host/TypeScriptHost.kt`;
- the desktop game launcher: `game/GameMain.kt`, `GameBin.kt`, `GameGraphics.kt`, `GameLoop.kt`, `GameStartup.kt`,
  `GameView.kt`. Only the desktop game jar uses them, through `Main-Class: com.pafoid.skate.game.GameMainKt`, and
  only they reach `Window` and `DesktopPlatformHost`.

Packages may be split across modules: for example `engine/core` has `Engine.kt` in runtime and `Window.kt` in
desktop. That works on the JVM classpath (there is no JPMS here) and on Android. The one catch is Kotlin `internal`
(§3.3).

### 1.1 Resources

| Resource | Goes to | Why |
|---|---|---|
| `META-INF/services/*` (5 files; all name desktop implementations) | `engine-desktop/src/main/resources` | ServiceLoader entries follow their classes |
| `textures/default.png`, `app_icon.png`, `fonts/` | `engine-runtime/src/main/resources` | `engine/assets/Assets.kt` and `EngineDefaults.kt` load them; the Android player needs them |
| `samples/showcase/**` | `engine-runtime/src/main/resources` | loaded by `game/samples/FeatureShowcase.kt` |
| `scripting/ts-prelude.js` | the module that holds `TypeScriptHost.kt` | loaded by it |
| everything else (`editor/`, `templates/`, `assetstore/`, `blender/`, `mocap/`, `licenses/`, `textures/lightbulb.png`, `textures/video_cam.png`) | stays in `src/main/resources` | only the editor loads them; tests read `textures/lightbulb.png` by path |

### 1.2 Why the final home, and what still blocks it

The runtime sources form one large cycle: ECS, components, assets, render and systems, about 459 files. My estimate
(imports plus same-package names, comments and strings stripped; only the compiler is exact) is that **531 of the
981 runtime files** reach a file that still uses a desktop API. Placing files by what they reach today would put
the ECS in `:engine-desktop` and need a second large move later. TLG-55 §1 rejected that.

Placing files by final home instead needs one thing: no runtime file may reference a desktop file. On master, four
desktop-home files are still referenced from runtime code:

| Desktop file | Referenced from | Cut (owner) |
|---|---|---|
| `input/glfw/GlfwInputBackend.kt` | `core/Engine.kt:142` and `input/InputProvider.kt:20` (`GlfwInputBackend()` as the default) | **INP**: get the `InputBackend` from the platform (ServiceLoader or `PlatformHost`), as `AudioDevice` does |
| `platform/SteamPlatformServices.kt` (+ `SteamPeerNetwork.kt`) | `platform/NoOpPlatformServices.kt:84` (the factory's default `SteamPlatformServices.tryCreate()`) | **NET**: a `PlatformServices` provider found through ServiceLoader, registered by desktop |
| `scripting/host/TypeScriptHost.kt` | `ecs/systems/ScriptingSystem.kt:43` (`register(TypeScriptHost())`) | **SCR**: script hosts found through ServiceLoader |

The other files the ratchet still lists (28 in `ALLOWED`) are runtime-home: their final form has no desktop API
(`SkeletonComponent`, `LightBuffer` and `SdfFont` move to `NativeMemory`; `StreamingPlayer` and the Assimp loaders go
behind decoder seams; AWT users such as `FoliageMasks` and `IcoWriter` use only the JDK). They go to
`:engine-runtime` now and are fixed in place later. That edits files without moving them, so no second large move is
needed.

## 2. Build files

### 2.1 New and changed files

- `settings.gradle`: `include(':engine-runtime', ':engine-desktop')`.
- `engine-runtime/build.gradle.kts` (new): Kotlin JVM, serialization, toolchain 17, `allWarningsAsErrors` (the
  `allprojects` block in the root covers it).
  - `api`: JOML (+ primitives), coroutines, serialization-json. Their types appear in engine signatures.
  - `implementation`: libbulletjme and joltjni (classes only), snaploader, LuaJ, Netty transport and buffer, javamp3,
    Kotlin reflect, the five kotlin-scripting artifacts.
  - **Interim** `implementation`: `lwjgl` (core), `lwjgl-stb` and `lwjgl-assimp` as class jars without natives, for
    the runtime-home files the ratchet still lists. No GLFW, OpenGL, OpenAL, Vulkan, ImGui, Steam, Graal, JGit or
    JTS, provided the three cuts in §1.2 are done first (Q1).
- `engine-desktop/build.gradle.kts` (new): `api(project(":engine-runtime"))`; LWJGL glfw, opengl, openal, stb,
  tinyfd, vulkan, shaderc and vma with Windows natives; steamworks4j; Graal polyglot, js-community and the TypeScript
  webjar; imageio-webp; Bullet `SpRelease` and Jolt `ReleaseSp` natives as `runtimeOnly`.
- Root `build.gradle.kts`:
  - `api(project(":engine-desktop"))`. `tools:cli` and `tools:mcp` keep `implementation(project(":"))` and see the
    engine through this `api` chain.
  - The root keeps its whole library list for now. Duplicates resolve to the same artifacts, so the
    `runtimeClasspath`, and with it `gameLibsJar` and the platform libs jars, do not change. Trimming the root to what
    `editor/**` imports is a later, separate task.
  - `gameJar.classes.from(...)` takes the root's `main` output plus both modules' `main` outputs. Today it takes the
    root's, which holds everything.
  - `jacocoTestReport`: `classDirectories` and `sourceDirectories` add both modules. Without this, engine coverage
    drops to zero on CI.
  - `runGame`, `completeScript` and `testGpu`: no change. They use the root's runtime classpath, which now includes
    the modules.
- **`internal` across modules** (§3.3): the root's `compileKotlin` and `compileTestKotlin`, and the desktop module's
  `compileKotlin`, get `-Xfriend-paths=` naming the modules' class outputs. Today everything is one Kotlin module and
  `internal` is visible everywhere. Friend paths keep that, so no `internal` has to become `public`. KGP's
  `associateWith` works only inside one project, so it is not an option. The plumbing is proven in the prep step
  (§4, P1), where the modules are still empty.
- `android/build.gradle.kts`: `engineNativeLoaderSources` copies from `src/main/kotlin`. It changes to copy from
  `engine-runtime/src/main/kotlin` (every file it lists is runtime-home). The prep step can list both roots, because
  Gradle ignores a missing `from` directory. Replacing the copy with `implementation(project(":engine-runtime"))`
  stays an AND task, for when the interim LWJGL jars are gone.

### 2.2 Unchanged

The tests stay in the root `src/test/kotlin` and see all three modules. `build.sh test|gpu|compile|full` keep their
meaning. The IntelliJ run configuration (`PAFSK8.xml`, module `skate.main`) is unchanged. IntelliJ re-imports the
two new modules.

## 3. What breaks, and for whom

### 3.1 Code that assumes one build directory

| File | Breaks | Fix (owner) |
|---|---|---|
| `engine/utils/GameJarLocator.kt:42-46` `besideEditor` | In a dev run it derives `build/libs` from its own class directory, which becomes `engine-runtime/build/classes/...`. `gameJar` writes to the root's `build/libs`, so the editor's export no longer finds the game jar. `buildTimeOf(GameJarLocator::class.java)` measures the wrong module the same way. | **AST** (exports): the editor passes the code source of an editor class (`Main.kt`), or the search walks up to the directory holding `settings.gradle`. Behaviour-neutral today, so it can land before the move. |
| `tools/scripts/verify-game-jar.sh` | writes its probe to `src/main/kotlin/.../game/` | path to `engine-runtime/...` (TLG, in the move commit) |

`SharedScriptCache` (lists `SkateScript`'s package from its own code source) and `KotlinScriptHost`
(`wholeClasspath = true`) keep working: the API package lives whole in one module.

### 3.2 Tests that read source files by path

96 test files name `src/main/...` paths: 38 architecture guards and about 58 domain tests. Paths under `editor/` and
`src/main/resources/editor` do not move. About 57 files walk or read `engine/` or `game/` sources, or the whole
`com/pafoid/skate` tree. With split packages, rewriting each path to a single new directory is wrong: a walk of
`engine/core` must cover both modules.

Fix: a test helper `architecture/MainSources` with `roots` (`src/main/kotlin`, `engine-runtime/src/main/kotlin`,
`engine-desktop/src/main/kotlin`, each skipped while missing). It provides `walk("engine/assets")` over all roots and
`file("engine/physics3d/CookedCollisionMeshReader.kt")`, which finds the one root that has the file. The 57 call
sites move to it in the prep step. The change is behaviour-neutral, since only `src/main/kotlin` exists before the
move. Owners: QA for `architecture/`, the domains for their tests. Done in one mechanical commit by TLG, if the lead
prefers.

After the move, `RuntimeDesktopApiGuardTest` walks `engine-runtime` only. `DESKTOP_PACKAGES` and
`DESKTOP_IMPLEMENTATIONS` disappear: the directory now says it. A new `ModuleLayoutGuardTest` fails when a `.kt` file
appears under `src/main/kotlin/com/pafoid/skate/engine` or `.../game`. That catches a file a branch adds at the old
path after it merges master. Such a file would otherwise compile silently into the editor module.

### 3.3 `internal`

`engine/` and `game/` declare `internal` members in 154 files. Tests, the editor and desktop files in split packages
use some of them. Without friend paths, each of those uses is a compile error. With friend paths (§2.1) nothing
changes in the source. The one visible effect: the JVM names of `internal` functions are mangled with the module
name (`foo$skate` becomes `foo$engine_runtime`). Nothing in `src/` or `tools/` refers to a mangled name (grep for
`$skate` and `kotlin_module`: no hits).

### 3.4 Per domain

| Domain | Effect |
|---|---|
| all agents | After the move, every worktree commits its work, then merges master. Git's rename detection carries committed edits onto the moved files (about 980 renames, under the default `merge.renameLimit` of 7000). A file a branch **added** under `engine/` or `game/` stays at the old path, and `ModuleLayoutGuardTest` names it; the agent moves it with `git mv`. `module-split.py check-branches` (§4) reports both cases per branch before the lead merges. |
| all agents (instructions) | "Paths without a root are relative to `src/main/kotlin/com/pafoid/skate/`" becomes "...relative to `com/pafoid/skate/` under `src/main/kotlin`, `engine-runtime/src/main/kotlin` or `engine-desktop/src/main/kotlin`". This is a sync-agents.sh header change (TLG, herd tooling). The owned paths themselves do not change. |
| INP, NET, SCR | the three cuts in §1.2 (Q1) |
| AST | `GameJarLocator` (§3.1) |
| AND | `engineNativeLoaderSources` path (§2.1). The Android player gets no game loop from `:engine-runtime`, because `GameLoop`/`GameStartup` are desktop-home. AND decides later what part of them to share. |
| QA | the guards move to `MainSources` (§3.2); `RuntimeDesktopApiGuardTest` simplifies; new `ModuleLayoutGuardTest` |
| REN | none required. `GlslToVulkan` keeps its package inside the runtime module |
| lead | the graph is rebuilt after the move (`.graphifyignore`: add `engine-*/src/main/resources/`) |
| CI | `ci.yml:132-134` `hashFiles('src/main/kotlin/.../engine/scripting/api/**')` changes to the runtime path. Without that change the cache key stays constant and the script cache goes stale. `testClasses` and `assemble` need no change. |
| builder | `MODULES` gains `engine-runtime` and `engine-desktop` (for `build.sh compile --module`). `tools/herdr/comment-scan.sh:68` adds both roots. |

## 4. The move as a script: `tools/herdr/module-split.py`

There is one file of rules at the top of the script: the desktop-home prefixes and files from §1, the resource table
from §1.1, and the allowed parked set, which is empty once Q1 (a) is done. The analysis prototype that produced the
numbers above, `deps.py`/`split.py`, is in my session scratchpad. It becomes the script's `plan` step.

| Command | Does |
|---|---|
| `plan [--json]` | Places every `engine/**` and `game/**` file and resource by the rules, builds the approximate dependency graph, and prints the counts, the desktop list and every runtime-to-desktop reference. **Exit 1 on drift**: a runtime file references a desktop file outside the parked set, or a desktop or runtime file references `editor/**`, `templates/**` or `Main.kt`. Run on a fresh master, it reports drift before anything moves. |
| `apply` | Needs a clean tree, HEAD on the current master tip and the prep commits present (`settings.gradle` includes both modules). Runs `plan`, then one `git mv` per file into `<module>/src/main/kotlin/com/pafoid/skate/<same path>` (and the resources), then commits `TLG-61: move engine/ and game/ into :engine-runtime / :engine-desktop (pure git mv)`. That is the only commit, with no content edits. It is idempotent: an already moved file is skipped, so a reset and re-run on a newer master give the same result. |
| `check-branches` | For each `agents/*` branch, `git merge-tree --write-tree` against the move commit: lists conflicts and files the branch added at the old paths. Run before the lead pushes the move. |
| `jar-diff <before> <after>` | Sorted entry lists of two `skate-game.jar`s. The expected difference is only `META-INF/engine-runtime.kotlin_module` and `META-INF/engine-desktop.kotlin_module` (new) and the contents of `skate.kotlin_module`. Every class entry is identical. |

The script has unit tests in the style of `builder_test.py` (rules, placement, drift and idempotence on a fixture
tree).

### 4.1 Order

**Prep (normal rounds, behaviour-neutral, no file moves). Each can land while the herd works:**

- P1 (TLG): `settings.gradle` includes the two modules, their build files, the root's `api` dependency, `gameJar`
  inputs, jacoco, friend paths, the Android `from` list, builder `MODULES`, `comment-scan.sh`, `ci.yml`
  `hashFiles` (listing both paths). The modules are empty, so the build proves the plumbing with no risk. Then
  `build.sh full`.
- P2 (TLG, mechanical, touches about 57 test files): the `MainSources` helper and its call sites. Before or after the
  cuts in P3.
- P3 (INP, NET, SCR, AST): the three seam cuts and the `GameJarLocator` fix.
- P4 (TLG): `module-split.py` with `plan`/`check-branches`/`jar-diff` and its tests. `plan` is pure Python (no Gradle), so the
  lead can run it on any master to see whether the window can open.

**The window (lead, between rounds, no agent mid-task):**

1. Everyone commits; the lead merges the round. On master: `python3 tools/herdr/module-split.py plan` must exit 0.
2. Build master's `gameJar` once and keep `build/libs/skate-game.jar` as the "before" jar.
3. `module-split.py apply` (one commit). Then a second small commit: `RuntimeDesktopApiGuardTest` on the new root,
   `ModuleLayoutGuardTest`, the runtime-only `hashFiles` path, `verify-game-jar.sh`, the sync-agents.sh header.
4. `build.sh full`, `build.sh compile --module engine-runtime`, then `jar-diff` against the "before" jar.
5. `module-split.py check-branches`, merge to master, every worktree merges master.

If master moves between steps 1 and 5, reset and re-run `apply` (it is idempotent).

Done-when (TLG-61): the three modules build, the guards pass, `jar-diff` shows only the module files, the editor
starts (the human checks; agents never launch it), and the full suite is green.

## 5. Questions for the human

**Q1. The three seam cuts (INP, NET, SCR): before or after the move?**

- (a) Recommended: before (P3). `:engine-runtime` then has no GLFW, Steam or Graal on its classpath from day one,
  the four files land in `engine-desktop` directly, and the move is the only move.
- (b) After: the four files are parked in `engine-runtime` (same packages), the runtime classpath also carries
  `lwjgl-glfw`, steamworks4j and Graal, and a second 4-file `git mv` follows the cuts.

**Q2. The interim LWJGL jars in `:engine-runtime` (core, stb, assimp, classes only).**

- (a) Recommended: accept them until the 28 runtime-home files of the ratchet are migrated. The 2a guard keeps the
  list shrinking, and the move does not wait on about ten unrelated tasks.
- (b) Wait to move until the ratchet is empty, so the runtime classpath is clean on day one. The window then depends
  on AST, AUD, REN, ANI and GUI work, and the risk of drift grows meanwhile.

**Q3. Who changes the 57 test files that read sources by path (P2)?**

- (a) Recommended: TLG, in one mechanical commit in a quiet round (one-line changes, easy to merge).
- (b) Each owner, as part of their next task.
