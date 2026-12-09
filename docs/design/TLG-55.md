# TLG-55: Gradle split `:engine-runtime` / `:engine-desktop` / `:editor` (TLG-12 slice 2)

Status: **approved by skate-lead, 2026-12-08: Q1 (a), Q2 (a), Q3 (a).** 2a is done in TLG-55; 2b is TLG-61, after
slices 3 and 4. Author: skate-tooling.
Parent: docs/design/TLG-12.md §4 and §6, slice 2.

## 1. Why this stops before the build change

Slice 2 asks for a `:engine-runtime` module with no LWJGL, AWT, ImageIO, ImGui, Graal or Steam imports, holding
the engine and game runtime. On master today that module can't hold the engine core: the ECS and every component
still reach LWJGL. Slices 3 (`NativeMemory`) and 4 (the platform seams) remove those links, but in the TLG-12 order
they come after slice 2.

Measured on master `9c482428f`. Imports plus same-package names, comments and strings stripped: an estimate, since
only the compiler gives the exact set.

| | Files |
|---|---|
| Runtime sources (`engine/**`, `game/**`) | 882 |
| Import a forbidden API themselves | 75: 22 in `render/rhi` (GL and Vulkan backends), the rest in loaders, input, audio, window and time, `RenderComponent`, `FeatureShowcase`, Steam |
| Depend on one of those, directly or not (so they can't compile without LWJGL on the classpath) | **642** |
| Could go to `:engine-runtime` now | **~240**: leaf code in render, animation, assets, physics3d and utils |

What keeps the core out:

- `Component.kt` names every component type (the `when` in its type registry);
- `RenderComponent` imports `org.lwjgl.system.MemoryUtil`, and `SkeletonComponent` reaches the GL backend;
- `GameObject`, `Scene`, `Transform` and `GameMain` all go through `Component.kt`, so they stay out;
- even after slice 3 removes `MemoryUtil`/`MemoryStack`, the estimate stays at ~240. The seams of slice 4 (render
  backend selection, window, input, audio, loaders) are what free the core.

Done now, slice 2 would:

- move about 880 files on master, while every herd worktree has open edits in them;
- give a `:engine-runtime` without the ECS or `GameMain`, so the game jar still needs `:engine-desktop` for
  everything that matters;
- need a second large move once slices 3 and 4 land (most of the 642 files go from desktop to runtime).

## 2. Proposal: split slice 2 into a guard now and the module move later

**2a, now (TLG, S): a ratchet guard, no build change.** An architecture test in the style of `PlatformApiGuardTest`
on the runtime sources (`engine/**`, `game/**`):

- it lists the files allowed to import LWJGL, AWT, ImageIO, ImGui, Graal or Steam: today's 75;
- desktop-only packages that will form `:engine-desktop` are exempt by path: `render/rhi/opengl`, `render/rhi/vulkan`
  and later the GLFW host;
- the test fails when a new file adds such an import, and when a listed file no longer has one, so the list only
  shrinks;
- slices 3 and 4 remove their files from the list as they migrate them, so the list shows how far Phase 1 has come.

This gives slice 2's guard now, with no change to the build, the game jar, the editor, the builder or the herd's
worktrees.

**2b, after slices 3 and 4 (lead + TLG, L): the real split.** Once the list holds only what is truly desktop
(GL/Vulkan backends, GLFW host, LWJGL input, OpenAL, STB, Assimp), the move is mostly one-way and done once:

- `engine-runtime/src/main/kotlin`: `engine/**` and `game/**` minus the desktop set. Its dependencies are JOML,
  coroutines, serialization, Bullet and Jolt (class jars), LuaJ, Netty, javamp3 and Kotlin reflect and scripting.
  It has no LWJGL, ImGui, Graal, Steam, JGit or JTS. Its classpath is then the guard, so the compiler refuses a
  forbidden import; the 2a test stays as a readable message;
- `engine-desktop/src/main/kotlin`: the desktop set, depending on `:engine-runtime` and LWJGL (with natives),
  steamworks4j and GraalJS;
- `:editor` is the root project, unchanged in place: `src/main/kotlin` keeps `editor/**`, `templates/**` and
  `Main.kt` (see Q2);
- tests stay in the root `src/test/kotlin` and see all three modules. `build.sh test`, `gpu`, `compile` and `full`
  keep their meaning;
- `gameJar` takes its classes from the three modules' outputs, as it now takes the root's: same entries, same
  `Main-Class`. `gameLibsJar` drops the editor-only libraries as today (`isEditorOnlyLib`), now also ImGui if the
  editor is the only user;
- `tools:cli` and `tools:mcp` keep `implementation(project(":"))`.

Done-when for 2b is TLG-55's: the three modules build, the guard passes, the desktop game jar and editor run as
before (the jar's class list is diffed before and after), and the full suite is green.

Moving files: done as one commit of pure `git mv` (no content edits), merged by the lead between rounds, after
which every worktree merges master. Git's rename detection carries the agents' later edits onto the moved files.

## 3. Decisions (skate-lead, 2026-12-08)

- Q1 (a): the guard now (TLG-55), the module move later as **TLG-61**, after slices 3 and 4.
- Q2 (a): the root project stays the editor.
- Q3 (a): real directories `engine-runtime/` and `engine-desktop/`.

The questions as asked:

**Q1. Order.**

- (a) Recommended: 2a now, and the module move (2b) after slices 3 and 4.
- (b) Move now with what can go (~240 files in `:engine-runtime`), and move the rest as the seams land. This means
  several large moves while the herd works.
- (c) Skip the guard and do only 2b, after slices 3 and 4.

**Q2. Where the editor lives.**

- (a) Recommended: the root project stays the editor (no move of `editor/**`, the tests or the IntelliJ run
  configuration). The builder's `""` module is the editor.
- (b) A real `:editor` subproject: the root becomes an aggregator. `editor/**` and the tests move, and the builder's
  module table, CI and `PAFSK8.xml` change.

**Q3. Moved directories or filtered source sets for 2b.**

- (a) Recommended: real directories (`engine-runtime/`, `engine-desktop/`). Each file's module shows in its path,
  and IntelliJ imports it cleanly.
- (b) All modules point at `src/main/kotlin` with include/exclude lists, and no file moves. Merges stay easy, but
  IntelliJ rejects one content root shared by several modules, and each new file needs a list edit.

## 4. 2a as built (TLG-55)

- `src/test/kotlin/com/pafoid/skate/architecture/RuntimeDesktopApiGuardTest.kt` scans `engine/**` and `game/**`
  (code only: comments and strings are skipped) for imports and qualified names of LWJGL, AWT, ImageIO, ImGui,
  GraalJS and Steam.
- `engine/render/rhi/opengl/` and `engine/render/rhi/vulkan/` are exempt: they go to `:engine-desktop` whole. That
  accounts for 22 of the 75 files in §1.
- `ALLOWED` lists the other 53 files with the API families each uses (`lwjgl-memory` for `BufferUtils`,
  `MemoryUtil` and `MemoryStack`; `glfw`, `openal`, `stb`, `assimp`, `tinyfd`, `awt/imageio`, `graal`, `steam`).
  They are grouped by the slice that removes them: 3 (14 files that use only memory), 4 (window and loop, input,
  audio, decoders and loaders), and the desktop-only ones TLG-61 moves (screenshots and visual tests, Steam,
  TypeScript).
- The test fails on a new file, on an API added to a listed file, and on a listed API no longer used.
- Round 57 (after ECS-48/49/50, INP-24, AUD-25, AST-70, REN-82): the desktop implementations behind the new seams
  (`LwjglNativeAllocator`, `DesktopPlatformHost`, the window files, `GlfwInputBackend`, `LwjglAudioDevice`) moved
  to a second list, `DESKTOP_IMPLEMENTATIONS`. Each is checked per API but is not expected to shrink; TLG-61 moves
  them to `:engine-desktop`. `ALLOWED` dropped from 53 to 28 files. `engine/assets/project/FileTypes.kt`, moved from
  the editor by ECS-48, brought a new Assimp use into the runtime. It is listed in `ALLOWED` and reported to AST.
- Tests: `build.sh test --tests "com.pafoid.skate.architecture.*"`.
