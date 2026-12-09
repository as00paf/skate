# TLG-55: Gradle split `:engine-runtime` / `:engine-desktop` / `:editor` (TLG-12 slice 2)

Status: **proposal for skate-lead, 2026-12-08. No build change made.** Author: skate-tooling.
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

## 3. Questions for the lead (and the human if needed)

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

## 4. If Q1 is (a): the 2a task for TLG

- A `RuntimeDesktopApiGuardTest` in `src/test/kotlin/com/pafoid/skate/architecture/`, with the 75 files listed and
  grouped by the slice that removes them (3: `org.lwjgl.system`; 4: GLFW, input, OpenAL, STB, Assimp, AWT/ImageIO;
  stays desktop: `rhi/opengl`, `rhi/vulkan`).
- `docs/design/TLG-12.md` §6: slice 2 split into 2a and 2b, with 2b depending on slices 3 and 4.
- Tests: `build.sh test --tests "com.pafoid.skate.architecture.*"`.
