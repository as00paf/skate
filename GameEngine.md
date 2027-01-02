# Skate Engine — Domain Backlog

Skate is a 3D game engine and editor written in Kotlin (JVM 17). It uses LWJGL (OpenGL, GLFW, OpenAL, Assimp, stb), JOML, Dear ImGui, Bullet physics (libbulletjme) and a custom ECS. It started as an engine for skateboarding games but must work for **any** 3D game. The codebase is far along, but every area needs improvement and some systems need a full rewrite.

This file holds the rules, ownership and goals for engine work. The tasks themselves live in the `issues` tracker (`.issues/` at the repo root). It is written for both humans and coding agents.
Each domain has a dedicated agent (see [Agents & herdr](#agents--herdr)).

---

## How to use this file

Tasks are tracked with the `issues` command-line tool (on the PATH; source in `/mnt/c/workspace/c_workspace/issues`, `issues help` for every command). Never read all of `.issues/` or `docs/backlog-archive.md`. Ask the tool for what you need:

```bash
issues show REN-45            # one task: Do, Done when, Deps with their status
issues ready REN              # todo tasks of a domain whose deps are done, by priority
issues list -s doing          # who works on what
issues search "foot ik"       # find related tasks
```

Done tasks are moved to [`docs/backlog-archive.md`](docs/backlog-archive.md) with `issues archive`. A dependency that is no longer a live task is done. Agents in git worktrees get `ISSUES_DIR` from `tools/herdr/herd.sh`, so they always read the lead's live tracker, not their branch's copy.

**Task fields**

| Field | Meaning |
|-------|---------|
| status | `todo` `[ ]`, `doing` `[~]` (with assignee), `done` `[x]`, `blocked` `[!]` (with reason) |
| `P0` | Broken or blocking other work — do first |
| `P1` | Core capability needed for a usable engine |
| `P2` | Important improvement, not blocking |
| `P3` | Nice to have / future |

Order (human, 2026-12-23): engine bugs are `P1`, engine work and the CrashBang! game are `P2`, samples and template content (`SMP`, and tasks that only change a template) are `P3`. Dispatch in that order.

A task body has `- Do:` (concrete steps) and `- Done when:` (verifiable acceptance criteria); `deps` lists other task IDs. Only `skate-lead` creates tasks and changes their status (`issues new/start/done/block/archive`); domain agents report `DONE`/`BLOCKED`/`NEEDS` lines instead.

**Rules for agents**

1. Only work on tasks in **your domain** (the ID prefix). You may change another domain's files when the change belongs to your own domain's feature (human, 2026-11-28: e.g. `skate-render` working on the Render Graph panel instead of `skate-editor`, or a registration an architecture guard requires); follow that domain's conventions and list those files in your DONE line so the lead can have the owner review them. Any other change in another domain: report it to `skate-lead` (one `NEEDS <PREFIX>` line per prefix) instead of making it. Also: the lead may assign a task to another agent explicitly (`[~] @agent` on that task, e.g. EDT tasks spread across agents from round 16); the assignee owns it, follows the target domain's conventions, and the domain owner reviews.
2. Pick the highest-priority task from `issues ready <PREFIX>`. Before you start, read the code under the domain's paths.
3. Start every rewrite (`REWRITE` in the title) with a short design note in `docs/design/<task-id>.md`. Ask the lead for approval before you write code.
4. Respect the architecture guards in `guards/src/test/kotlin/com/pafoid/skate/architecture/` (source-only) and `src/test/kotlin/com/pafoid/skate/architecture/` (class-loading) (engine ↛ editor, physics via factory, UI mutations through `Command` + service layer).
5. Unit tests (JUnit 5 + mockk) cover logic that can go wrong and bugs that were fixed, not the trivial (human, 2026-12-23: "overkill"): no test for a default value, a label, tooltip, colour or icon, a menu entry or on/off option, a constant, a pass-through wrapper or the absence of something, and no new guard test unless the lead asks for one. **No integration tests for now.** Name tests `Area_Behavior`. A task may ship without a test: say so in the DONE line.
6. Keep the build green: `cmd.exe /c gradlew.bat test` from WSL/herdr, or `.\gradlew.bat test` on Windows. Testing tiers (human, 2026-11-28): agents run the test classes that cover their change, lint and `architecture.*` before DONE as one `tools/herdr/build.sh check` (human, 2026-12-22; no whole packages, and windows only for changes judged by eye: human, 2026-12-23); each landing is checked again with the guards and the affected tests, the integrator runs a quick GPU set on `landing` a few times a day, and each batch's sharded CI runs the unit suite: no local full suite, it stalls the build queue for ~20 minutes. The full graphics comparison (the showcase on GL ES and Vulkan) runs once a day at most, on `landing`, in the background; no change asks for it, no merge waits for it, and a failure becomes a task for its owner (human, 2026-12-24).
7. Only `skate-lead` changes tasks in the `issues` tracker (create, status, archive). Domain agents read tasks with `issues show`/`ready`/`list`/`search` and report status back to the lead.
8. No backward compatibility while the engine is a work in progress: don't add migrations or upgrade-on-load code for old saved scenes/projects; the human recreates content. No game built on the engine exists until the human explicitly says so (human, 2026-11-29; CrashBang does not count yet: human, 2026-12-22), so never keep a code path working for "existing games" or older projects: if nothing in the repo uses a path, delete it. Instead, keep the **default projects** current: when a feature lands, update the default skate project (`PrefabsGenerator` default scenes) and the CLI samples to use it, and remove test-only content from them. The default editor project includes the **Feature Showcase** scene(s), which the human uses for manual testing: every new user-visible component or feature adds a small, labeled demo there in the same task.
9. **Feature Showcase upkeep** (human, Discord 2026-11-17): every task that adds or changes a user-visible feature puts its demo in the right scene (rule 12: `MainScene` if skateboarding-related, else the Feature Showcase) in the same task or names an `SMP` follow-up in its result; the lead adds that follow-up before marking the task done. The current feature checklist is in `docs/samples.md` § "Feature checklist (rule 9)".
10. **Responsive editor** (human, Discord 2026-11-17): process-intensive editor work (project creation, imports, packing, scene loading, generation, baking) runs off the UI thread with coroutines and reports progress; only GPU uploads and ImGui calls stay on the main thread.
11. **Questions to the human** (human, 2026-11-17): agents never ask the human directly; they put questions in a design note or a `BLOCKED` line, and the lead asks them with the question tool, one decision per question with a recommended option.
12. **Human-testable content lives in the two scenes** (human, 2026-11-25; widened 2026-12-05: "I just want new features, fixes and additions to the editor and demos to be testable and have a clear description on how to test them."): every new feature, fix and editor or demo addition is testable and comes with a clear description of how to test it; a new feature gets a labeled demo in the **default scenes** in the same task: `MainScene` if it is skateboarding-related (player, board, tricks, camera, skatepark, HUD), the **Feature Showcase** scene otherwise (`FeatureShowcase.populate`; sample `ShowcaseSeed.kts`). Whatever needs human testing (objects, components, scripts, UI, audio, particles, ...) is placed there ready to use, so the human never creates game objects or components by hand. The task's `docs/testing/<TASK-ID>.md` steps say which scene and object to look at, not how to build it. A task with no scene content cannot be marked `DONE` unless it states why none is needed. **Proof in proportion** (human, 2027-01-01): a `docs/testing/<TASK-ID>.md` page, picture strips and measurements are made only when the change is risky or the human will look at the result; for anything else one line in the DONE line on how to try it is enough. Small polish found along the way is one line in the report; the lead files it as a `P3` task in the tracker, never in a separate document. Open tasks come before new ones, except real bugs and the human's requests.
13. **Minimal comments** (human, 2026-11-25; tightened 2026-12-20): the only acceptable comments are KDoc on public APIs in the engine modules (`engine-runtime`, `engine-desktop`); no inline `//` or plain block comments anywhere, and no KDoc outside the engine modules. `CommentRulesGuardTest` ratchets this: `config/comment-baseline.txt` lists today's offenders per file and a file may never exceed its count (shrink it with `SKATE_COMMENT_BASELINE_UPDATE=1` only after deleting comments). Default to no comments. Never add narrating ("what") comments, section banners (`// --- ... ---`), boilerplate KDoc that restates names/types, commented-out code, or task-ID comments. Only add a comment when a non-obvious *why* (invariant, ordering constraint, or native/API quirk) cannot be conveyed through naming alone. When you edit a file, delete its unnecessary comments in the same change (human, 2026-12-05).
14. **Kotlin code quality** (human, Discord 2026-12-05): (a) Kotlin only, no Java sources. (b) Import types and functions; never write fully qualified names such as `com.pafoid.skate.editor.data.ViewportFocusReport()` in code. (c) Use a companion object only when it needs class-private access or an interface; otherwise use top-level `const val`s and functions, an `object`, or constructor parameters (a shared `Json` instance is passed in, not held in a companion). (d) No `TODO` comments: open an issue instead (domain agents report it in their result as `NEEDS`). (e) Shared constants and helpers (world up vector, hashing such as MD5/SHA-1, JSON parsing) live in one place and are reused, never redefined. (f) Top-level classes that are used outside their file get their own file; split files past ~500 lines by responsibility. (g) Packages group code that belongs together; split a package that collects unrelated files. (h) No non-null assertions (`!!`) in main or test code (human, 2026-12-20): use `?.let`, `?:`, `requireNotNull`/`checkNotNull` with a message, a local `val` after a null check, or a non-null type. `NonNullAssertionGuardTest` ratchets this against `config/non-null-assertion-baseline.txt`: a file's count may only shrink (lower it by hand when you remove one).
15. **CLI and MCP parity** (human, Discord 2026-12-10): the headless CLI (`tools/cli`) and the MCP server (`tools/mcp`) can do everything the editor can do with project data (create, edit and inspect projects, scenes, entities, components and assets; import; bake; validate; export). A task that adds or changes an editor capability exposes it to the CLI and MCP in the same task, through the same command or service code the editor uses (no second implementation), or names a `CLI` follow-up in its result; the lead adds that follow-up before marking the task done. View-only editor state (layout, camera, selection, theming) is exempt.
16. **Where Python is allowed** (human, 2026-12-15, TLG-86): everything the engine, the editor, the CLI/MCP or the Gradle build runs is Kotlin. Python is allowed only (a) inside third-party tools that require it (Blender, MediaPipe), shipped as editor resources the editor runs; (b) for herd and CI tooling that must run outside Gradle (`tools/herdr`, `.github/workflows`); (c) for offline generators of committed assets and test fixtures, under `tools/scripts/` or next to the fixture's README, stdlib only when possible, with a docstring giving purpose, usage line and dependencies, and named by the asset or fixture they make. Guarded by QA-55.

**How work reaches master** (human, 2026-12-24)

1. The agent finishes, commits in its worktree and reports `DONE` with its sha.
2. The lead reviews it and answers "Accepted. Land `<sha>`".
3. The owner lands it from its own worktree (`tools/herdr/land.sh <sha>`) on the local branch `landing` and reports `DONE <ID>: landed <merge>`. Only then does it get its next task, which starts from `landing`.
4. The lead sends `landing` to master in batches (`tools/herdr/train.sh run`: 8 tasks or 2 hours, one PR), merges only when every check is green, then runs `train.sh merged`, `issues archive` and `ci-red.py`. A red batch stops landings until its fix has landed or the landing is reverted.
5. The integrator keeps `landing` healthy (conflicts between several agents, GPU tests) and never holds up a batch. Domain agents never push, never run the full suite and never wait for CI.

**PR size rules** (human, 2026-11-06/2026-11-07)

1. Keep PRs to about **100 changed files** and **8–10 tasks** (human, 2026-12-21; was 50–60 files and 3–6 tasks). Round 27 was 190 files — too many.
2. Anything larger is split across multiple tasks (one per task branch) or commits. The lead enforces this in review: work over the limit is split before it lands.
3. When a task spans many files, create sub-tasks with clear boundaries (e.g. "core logic", "editor integration", "export support"), each independently testable and reviewable.
4. Each agent's worktree branch contains its domain's changes, plus small edits in other domains' files when they are about its own domain (human, 2026-12-21: e.g. skate-animation changing the editor's animation windows), named in the commit message; other cross-domain changes go to separate tasks.
5. For rewrites (`REWRITE`), the design note must be approved before any code is written, and the rewrite is split into **testable slices of ≤50 files each**. No slice spans more than two domains (e.g. engine + editor).
6. Land early and often: each task lands as soon as it is accepted, and `train.sh` opens one PR per batch.

---

## Stabilization phase (human decision 2026-11-25)

Engine stabilization comes before any new feature: no new P2/P3 feature work and no new slices of in-progress features until step 5 is done. Order: (1) finish EDT-108, then EDT-107; (2) QA-20 audit; (3) GPL-40 design, then rewrite; (4) bug and P0/P1 fixes (BUG-019/020/021, flaky tests, REN-47, REN-49, AST-49, EDT-114); (5) round 41b green and tested by the human, then features restart. Every engine feature must be represented and configurable in the editor.

## Ownership map

| Prefix | Domain | Agent | Primary paths |
|--------|--------|-------|---------------|
| `REN` | Rendering (renderer, RHI, materials, lighting, shadows, post-fx, particles, fog, textures) | `skate-render` | `engine/render/**`, `assets/Shaders/**`, `engine/environment/**`, `engine/terrain/**`, `engine/procedural/**`, `engine/utils/ShaderConst.kt`, `TextureSlots.kt`, `RenderConsts2D.kt` |
| `VK` | Vulkan RHI backend for exported games (swapchain, frames in flight, descriptors, SPIR-V, pass parity) | `skate-vulkan` | `engine/render/rhi/vulkan/**` |
| `AND` | Android export (GL ES 3.2 backend, Android player app, Android input/audio, APK assembly, Play Store) | `skate-android` | `engine/render/rhi/gles/**`, `engine/export/android/**`, `android/**` (repo root) |
| `AST` | Asset management, serialization, export & packing | `skate-assets` | `engine/assets/**`, `engine/utils/Assets*.kt`, `engine/utils/ProjectExporter.kt` |
| `ECS` | Entity-component-system core | `skate-ecs` | `engine/ecs/**` (except physics/animation/audio/input systems), `engine/core/**`, `engine/events/**`, `engine/project/**`, `engine/settings/**`, `engine/utils/**` (except the AST and REN files), `engine/EngineExtensions.kt` |
| `PHY` | Physics | `skate-physics` | `engine/physics3d/**`, `engine/ecs/systems/PhysicsSystem.kt`, `RagdollSystem.kt`, collider/rigid-body components |
| `ANI` | Animation | `skate-animation` | `engine/ecs/systems/AnimationSystem.kt`, `Animator.kt`, `Skeleton*`, `BoneOverride.kt`, `engine/assets/loaders/AnimationLoader.kt`, `BoneNameMapper.kt` |
| `AUD` | Audio | `skate-audio` | `engine/audio/**`, `AudioSystem.kt`, `AudioComponent.kt`, `SoundLoader.kt` |
| `INP` | Input | `skate-input` | `engine/input/**`, `InputSystem.kt`, `InputStateComponent.kt` |
| `GPL` | Gameplay: player/skate controllers, camera, prefabs, skateboarding as an engine feature (TLG-85) | `skate-gameplay` | `engine/gameplay/**` (incl. `engine/gameplay/skate/**`, the skate components and systems), `PlayerController.kt`, `engine/assets/prefab/PrefabsGenerator.kt`, `assets/Data/strings/game/hud*.properties` |
| `GUI` | In-game (runtime) UI | `skate-gameui` | new `engine/ui/**` |
| `SCR` | Scripting (Kotlin Script, then TypeScript / Lua) | `skate-scripting` | `ScriptingSystem.kt`, `NativeScriptComponent.kt`, new `engine/scripting/**` (incl. `engine/scripting/modules/**`), `engine/modules/**` (TLG-93) |
| `NET` | Multiplayer & Steam | `skate-online` | `engine/net/**`, `engine/platform/**` (platform services, Steam), `services/online/**` and the root `render.yaml` (Skate online service, NET-22) |
| `EDT` | Editor (ImGui, viewport, gizmos, UX, i18n, theming) | `skate-editor` | `editor/**`, `app/**`, `assets/strings/**` |
| `CLI` | CLI, MCP and the editor operation framework (2026-12-13) | `skate-cli` | `tools/cli/**`, `tools/mcp/**`, `editor/operations` framework (Operation, EditorSession, EditorOperations; area operation files belong to the area owner), `CliMcpParityGuardTest` |
| `SMP` | Sample projects and game templates (2026-12-13) | `skate-samples` | `templates/**` (incl. `templates/showcase/**`, the Feature Showcase), `assets/Data/strings/game/showcase*.properties`, `docs/samples.md` |
| `TLG` | Tooling: herd tools, build and module structure | `skate-tooling` | `tools/herdr/**`, Gradle modules and build files, `engine/launcher/**` (game player entry point) |
| `QA` | Cross-cutting quality: bug triage, unit tests, standards | `skate-qa` | `src/test/**`, `engine-runtime/src/test/**`, `engine-desktop/src/test/**`, any file for fixes it is assigned |
| — | Planning, dispatch, review, batches to master, the task tracker | `skate-lead` | `GameEngine.md`, `.issues/**`, `docs/**` |

Paths are relative to `src/main/kotlin/com/pafoid/skate/` unless they start at the repo root.

---

## Domain goals

| Prefix | Goals |
|--------|-------|
| `REN` | Round 27+ (human, 2026-11-06): post-processing quality, render-graph clarity, an industry-standard grid, environment lighting and reflections, then terrain, vegetation and water. |
| `VK` | Full Vulkan support for **exported games**, chosen per project at creation (OpenGL stays the default; the editor always uses OpenGL); builds on the REN-12 RHI and the REN-13 spike. **Deferred indefinitely** (human, 2026-11-09): no LunarG SDK; VK-07 parked as P3; no agent works on VK until the human reopens it. `skate-render` helps with explicitly assigned VK tasks. |
| `AND` | Export any Skate game as an Android APK (TLG-12, approved 2026-12-07): GL ES 3.2 only, arm64; precompiled Kotlin scripts + Lua (no TypeScript); gamepad first, touch for UI; the FeatureShowcase APK installs and runs on the emulator and a GL ES 3.2 phone; desktop stays pixel-identical; Play Store last. **Active** (2026-12-08): the TLG-12 slices are filed (ECS-48..50, TLG-55/56, REN-82/83, AST-70..73, AUD-24/25, INP-24, SCR-19, EDT-166, QA-31, AND-1..8). |
| `AST` | The Asset Browser shows every asset type, one assets folder, export settings, an asset store, OSM city import, Blender support, and protobuf where it fits. |
| `ECS` | Deterministic seeds for games and procedural generation. |
| `PHY` | A Jolt backend selectable per project, a terrain heightfield collider, and water. |
| `ANI` | An animation authoring tool and animation from video. |
| `AUD` | A more complete audio implementation. |
| `INP` | A game-agnostic input abstraction (input is too tightly coupled with skateboarding). |
| `GPL` | A fuller skate demo with camera modes and standard control schemes, then plans for new game systems. |
| `GUI` | Menu parity between the editor and the game, and a map view. |
| `SCR` | Kotlin Script first; TypeScript and maybe Lua later. |
| `NET` | Multiplayer and Steam support. Publishing to Steam is dropped (human, 2026-12-14: Steamworks fee); keep the existing Steam code, file no Steam publishing tasks. |
| `EDT` | (human, 2026-11-06) Fix editor bugs, make every window, dialog and menu consistent, add beginner help, overhaul project creation. Editor UIs for a domain's own back end may be written by that domain's agent and reviewed by `skate-editor` (2026-11-17); EDT tasks may be lead-assigned to other agents (rule 1). |
| `CLI` | CLI and MCP parity with the editor (rule 15, docs/design/TLG-62.md). |
| `SMP` | Every template playable with keyboard and gamepad, with in-game instructions; the Feature Showcase covers every feature (rule 9). |
| `TLG` | A reliable, fast herd: build queue, integration and hooks; module split for Android export. |
| `QA` | A warning-free build. |

---

## Agents & herdr

Each prefix above maps to an agent definition:

- **Copilot CLI** (source of truth): `.github/agents/<agent>.agent.md`
- **OpenCode**: `.opencode/agents/<agent>.md` (generated: `tools/herdr/sync-agents.sh`)

[herdr](https://herdr.dev) runs the agents in persistent terminal panes and tracks their state (`working` / `blocked` / `idle`).

```bash
# from WSL, at the repo root (herdr server running)
tools/herdr/herd.sh                          # lead + all domain agents (kind and worktree mode: the running herd, else tools/herdr/herd.conf)
tools/herdr/herd.sh render physics editor    # lead + selected domains
tools/herdr/herd.sh --kind opencode render   # use OpenCode instead
tools/herdr/herd.sh --worktrees render ecs   # one git worktree per domain agent
```

The `skate-lead` agent picks ready tasks with `issues ready` and dispatches them:

```bash
herdr agent prompt skate-render "Work on REN-01 (issues show REN-01). Report back when done." --wait
herdr agent read skate-render --source recent-unwrapped --lines 120
```

See `tools/herdr/README.md` for details.
