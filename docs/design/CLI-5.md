# CLI-5: Project AI kit

Status: approved (revision 2, 2026-12-14). Questions A and B answered (see Decisions). Slice CLI-5a is CLI-7;
section "Notes from CLI-5a" records what the implementation verified or changed.

## Goal

Phase 61 step 3 (docs/plans/phase-61.md on master) builds CrashBang!, the first real game, in a separate repo. A
game-developer agent builds it, and that agent may use only what an engine user gets: New Project, the AI files it
writes, the editor, the CLI, the MCP server and the docs. So the AI files become the agent's whole manual. They must:

1. tell the agent enough to build a complete 3D game without the engine source;
2. load only what the current task needs (focused skills, not one big file);
3. stay true to the engine: the parts that list operations, components and the script API are generated from the
   engine's registries, and a sync test fails when a hand-written part names something that no longer exists;
4. work in the AI tools people actually use (Claude Code, GitHub Copilot, Codex and the other `AGENTS.md` readers);
5. reach existing projects when the engine changes.

## What exists today

| Piece | Where | State |
|---|---|---|
| `AGENTS.md` (58 lines) | `src/main/resources/templates/ai/AGENTS.md` | Layout, rules, a hand-written script API table, three CLI commands. No MCP, no operations, no components. |
| `skate-project` skill (17 lines) | `templates/ai/SKILL.md` → `.claude/skills/skate-project/SKILL.md` | A checklist that points back to `AGENTS.md`. |
| `copilot-instructions.md` (4 lines) | → `.github/copilot-instructions.md` | Points to `AGENTS.md`. |
| Writer | `templates/AiFiles.kt` | Replaces `{{projectName}}` and `{{template}}`, skips files that exist. Opt-in: `includeAiFiles` defaults to `false` (wizard, `skate create --ai-files`, `project.create`). |
| Operation reference | `docs/cli.md`, `tools/mcp/README.md` | Generated from `EditorOperations.all` (119 operations in 21 areas) by `CliDocs` / `McpDocs`, rewritten by their tests when stale. The project kit does not use them. |
| Script API reference | `ApiIndex` / `ApiCompletionProvider.apiReference()` (engine-runtime) | Built by reflection over the `Script*` API types, used by the editor's completion. `docs/scripting-api.md` is hand-written, with no sync test. |
| Component list | engine `ComponentRegistry` (addable types) | Used by Add Component and `component.add`. Nothing documents fields for an agent. |

Gaps that matter for an agent working outside the engine repo (each one is a slice below, or a `NEEDS` line):

- **The CLI and MCP are not in the editor's distribution.** `docs/cli.md` says to build them with Gradle from the
  repository root. A CrashBang agent has no engine checkout. The editor's `installDist` ships the game jar and the
  Android template, but not `skate` or `skate-mcp`.
- **Engine assets resolve from `user.dir`** (`EngineDefaultResolver`, `AssetsPacker`), with a classpath fallback.
  Whether `skate validate/pack/export` works from a game repo's folder with an installed CLI is unverified.
- **The agent cannot see the game.** No operation renders a frame to a PNG or records a video, and nothing runs the
  real game loop in a window. `scene.run` prints engine stats only. Building blocks exist: `FrameCapture` (read back
  a render target, write a PNG), hidden GLFW windows in the GPU tests and `Window`, `ScenePlaySnapshot` (the copy
  `scene.run` plays). Section "Pixel operations" designs the operations.
- **No scripted input.** Nothing can press a game action from outside, so an agent cannot play a level headless.
- **No game-test convention.** `scene.run` does not fail when a script throws. A game has no way to assert anything
  headless (the survey's Godot headless-testing skill builds its whole workflow on a runner that exits non-zero).
- **No operation search.** `skate ops [--area]` lists everything. With 119 operations, an agent greps the help, which
  Unity's skill warns against (survey below).
- **The script API reference is not generated** and many members have no doc string.

## Survey of existing skill collections (find-skills, 2026-12-14)

Searched with `npx skills find` for godot, unity, game development, game engine, mcp server and agents.md, and read
the skill files of the top results.

| Collection | Size / reach | What we reuse |
|---|---|---|
| [gamedev-skills/awesome-gamedev-agent-skills](https://github.com/gamedev-skills/awesome-gamedev-agent-skills) (15k stars; each Godot skill ~23k installs) | One skill per engine topic (`godot-nodes-scenes`, `godot-physics`, `godot-animation`, `godot-ui-control`, `godot-audio`, `godot-multiplayer`, `godot-export`, `godot-gdscript-headless-testing`...), plus engine-neutral `disciplines/` (game-feel, level-design, camera-systems, save-systems...) and a `router` skill. | **The split.** Our ten skills match their per-engine topics almost one to one. **The description form:** what the skill does, then `Use for ...`, then `Not for X (use skill-y)`, so two skills never claim one task. **The router:** a short entry skill that maps a request to the skill to read. Our `AGENTS.md` plays that role (it is read by every tool, a router skill is not). **Headless testing:** the runner must turn failures into a non-zero exit code, and the skill tells the agent to break one assertion on purpose to prove the runner fails. |
| [unity-technologies/skills](https://github.com/unity-technologies/skills) (1.4k stars; `unity-cli` 12k installs) | The engine vendor ships its own skills: `unity-cli`, `new-unity-project`, task skills (`fix-3d-physics-collisions`, `light-scene`, `create-ui`, `build-multiplayer-game`). | **CLI before MCP:** "When you can run shell commands, use the CLI, not the MCP server. MCP is for clients that have no shell." **Search, don't grep help:** the CLI has its own command search. **Read the reference page before acting, and say which page you read.** **Finish by checking the console has zero errors.** `new-unity-project`'s step list (concept, first playable loop, commit, hand-off report) is a model for a "new game" flow in our `skate-project` skill. |
| [github/awesome-copilot](https://github.com/github/awesome-copilot) `game-engine` (14k installs), `create-agentsmd` (13.5k); [getsentry/skills](https://github.com/getsentry/skills) `agents-md` (8.3k) | Generic engine advice; `AGENTS.md` writers. | Only conventions: `AGENTS.md` stays short and factual (commands, layout, rules) and links to detail instead of holding it. |
| Generic `game-development` skills (mindrally, davila7, ...; ≤1k installs) | Engine-neutral game-dev advice. | Nothing: low reach, and they do not know our engine. |
| anthropics/skills `skill-creator` (installed here) | How to write skills. | SKILL.md under ~500 lines, detail in `references/` files read on demand (progressive disclosure), a description that says when to use the skill; and **evals**: run fresh agents on real prompts with and without the skill. Slice QA below is that eval. |

We install none of these skills into projects. They target other engines, and a Skate project must not depend on a
third-party skill. Engine-neutral design skills (game-feel, level-design) could help the CrashBang agent; whether its
herd agent installs some is a lead decision for phase 61 step 3, not part of this kit.

## Which files each AI tool reads

Verified against each tool's documentation in slice CLI-5a before the file list is final; tools change often.

| Tool | Always-loaded instructions | On-demand skills | Agents | MCP config in the project |
|---|---|---|---|---|
| Claude Code | `CLAUDE.md` (not `AGENTS.md`) | `.claude/skills/<name>/SKILL.md` | `.claude/agents/<name>.md` | `.mcp.json` |
| GitHub Copilot (VS Code agent mode, coding agent) | `.github/copilot-instructions.md`, `AGENTS.md`, `.github/instructions/*.instructions.md` | Agent Skills: `.github/skills/`, also `.claude/skills/` | `.github/agents/*.agent.md` | `.vscode/mcp.json` |
| OpenAI Codex | `AGENTS.md` | Agent Skills: `.agents/skills/` | none in the project | user `config.toml` only |
| Cursor, Gemini CLI, OpenCode, others | `AGENTS.md` (Gemini via its `contextFileName` setting) | varies; OpenCode also reads `.claude/skills/` | varies | varies |

Consequences for the design:

- **`AGENTS.md` is the hub.** It is the one file every tool reads. It holds the rules and a table of the skills with
  their paths and when to read each one. A tool without skill support then reads a skill as a plain file when the
  table says to. That is what makes one copy of the skills work everywhere.
- **`CLAUDE.md` is one line:** `@AGENTS.md` (Claude Code's import syntax), so Claude Code loads the hub too.
- **`.github/copilot-instructions.md`** stays a pointer to `AGENTS.md`.
- **Skills live in one place**, `.claude/skills/skate-*/`, read natively by Claude Code, Copilot and OpenCode, and
  by everyone else through the `AGENTS.md` table. No mirrored copies (decision 1).
- **Agents are written for the two tools that load project agents:** `.claude/agents/` and `.github/agents/`, from
  one manifest (section "User-side agents").
- **MCP config:** `.mcp.json` and `.vscode/mcp.json`, both running `skate-mcp` with no path; the editor install puts
  it on the PATH (decision 5).

## The kit

### Files written into a project

```
AGENTS.md                              hub: what a Skate project is, rules, how to work, skill table   (≤ 120 lines)
CLAUDE.md                              @AGENTS.md
.github/copilot-instructions.md        pointer to AGENTS.md
.mcp.json, .vscode/mcp.json            skate-mcp server entry
.claude/skills/skate-<topic>/SKILL.md  ten skills below                                                (≤ 200 lines each)
.claude/skills/skate-<topic>/references/*.md  generated tables, read on demand
.claude/agents/skate-<role>.md         six user-side agents (Claude Code)
.github/agents/skate-<role>.agent.md   the same six agents (Copilot)
.gitignore entries                     Captures/ (screenshots and videos), Builds/
.skate/ai-kit.json                     kit manifest: engine version, file list and hashes (for updates)
```

`AGENTS.md` keeps today's layout and rules sections, and gains:

- **How to work** (from the Unity skill): use `skate` in a shell, the MCP tools when the client has no shell; find
  an operation with `skate ops --grep <words>` instead of guessing; `--dry-run` first for edits on a scene you have
  not inspected; after every change `skate validate .`, and for gameplay `skate run . --frames <n>` plus
  `skate op logs.list .` with zero errors; look at the result with `scene.capture` before calling visual work done;
  the editor overwrites hand edits while it has the project open, so edit project data through operations, not by
  hand.
- **The skill table:** name, path, "read when".
- **The agent table:** role, when to delegate to it, for tools that load project agents.

### The ten skills

Each skill's description follows the gamedev-skills form: what it covers, `Use for ...`, `Not for ... (skate-x)`.
Each body is hand-written guidance (concepts, the workflow, the common mistakes) with generated tables in
`references/`. Generated parts are named per skill below.

| Skill | Covers | Generated references |
|---|---|---|
| `skate-project` | Layout, `.skateproject` settings, assets and `.meta` files, asset references (`Assets/...`, `engine:...`), imports, strings and languages, input actions; the "new game" flow (concept, first playable scene, commit, hand-off). | `project.*`, `asset.*`, `file.*`, `input.*` operations; templates (`TemplateRegistry`); asset folders. |
| `skate-scenes` | Scenes, entities, transforms, hierarchy, components, prefabs and overrides, lights, environment, terrain, water, materials, navigation bake. | `scene.*`, `entity.*`, `component.*`, `prefab.*`, `environment.*`, `terrain.*`, `water.*`, `material.*`, `postprocess.*`, `render.*`, `navigation.*` operations; **component catalog** (every addable type and its fields, from `ComponentRegistry` and the inspector's field reflection). |
| `skate-scripting` | Script lifecycle, `ctx`, events between scripts, saves, random seeds, hot reload; Kotlin `.kts` first, TypeScript and Lua notes. | **Script API** from `ApiIndex` (types, members, signatures, docs); `script.*` operations. |
| `skate-operations` | How to drive the engine headless: `skate op/ops/batch`, kinds (query, edit, file, async), `--dry-run`, JSONL batches, MCP tools and their names, reading results and errors. | Full operation index (id, kind, one-line description, link to the topic skill that documents it). |
| `skate-physics` | Rigid bodies, colliders, layers, joints, vehicles and wheels, fracture, raycasts from scripts, tuning. | `physics.*`, `fracture.*` operations; physics components from the catalog; `ctx.physics`, vehicle API. |
| `skate-game-ui` | Runtime UI (canvas, layout, widgets, focus and gamepad navigation, fonts), HUD, menus, pause menu, localization. | `entity.createUi`, `entity.setUiRect`; UI components. |
| `skate-animation` | Clips, controllers and state machines, masks, root motion, IK targets, LOD. | `animation.*` operations; animation components. |
| `skate-audio` | Sources, buses, reverb zones, spatial audio, sound import. | `audio.*` operations, `asset.setSoundImport`; audio components. |
| `skate-ship` | Export targets (desktop, Android APK/AAB), packing, splash, icon, Steam settings, multiplayer config (`project.setNetConfig`), the server build. | `project.export/pack/installAndroid/set*Android*/setSteamSettings/setNetConfig`; export targets. |
| `skate-testing` | Testing a game: validate, `scene.run` with frames and a fixed `dt`, the project seed for repeatable runs, input timelines, `logs.list`, a smoke test per scene, checking a change really fails a test before trusting it (from the Godot skill); looking at the game with `scene.capture`, `scene.record` and `project.play`, and reading contact sheets. | `project.validate` checks; `scene.run`, `scene.capture`, `scene.record`, `project.play`, `logs.list` options; the input timeline format. |

Input is not its own skill: actions and bindings are project settings (`skate-project`) and are read from scripts
(`skate-scripting`). Every operation area maps to exactly one skill; the sync test enforces it.

### User-side agents

Decision 2: several agents. Knowledge stays in the skills; an agent file holds only a **job**: what it owns, what it
must not touch, the skills it reads before it starts, the tools it may use, how it checks its own work, and the
report it returns. The main session (the user's agent, or the CrashBang herd agent) plans the game and delegates a
piece to one of them; each works in its own context, so long logs and image reads never fill the main session.

Common rules, in every agent: edit scenes, prefabs and the project file only through operations (never by hand);
run `skate validate .` before reporting; never report visual work done without a capture; return a report of at most
20 lines: what changed (files, entities, operations run), how it was checked, open problems.

| Agent | Job | Owns / must not touch | Reads skills | Tools | Checks its work with |
|---|---|---|---|---|---|
| `skate-gameplay-programmer` | Game rules and behaviour: player and vehicle control, game modes, scoring, timers, AI opponents, saves, input actions. | Owns `Assets/Scripts/`, script properties, input actions, physics settings on gameplay entities. Does not place level geometry or style UI. | scripting, scenes, physics, project, testing | read, edit, shell, skate MCP | `scene.run` with an input timeline, `logs.list` with zero errors, a capture of the moment it changed |
| `skate-level-designer` | Levels: terrain, track layout, obstacles and jumps, prefab placement, spawn points, checkpoints, lighting and environment per level, navigation bake. | Owns scene layout. Changes scenes **only through operations** (no file-edit tool). Does not write scripts. | scenes, operations, physics, testing | read, shell, skate MCP | `scene.capture` from several cameras (overview, player start, each checkpoint), `scene.record` of a scripted run through the level |
| `skate-ui-designer` | HUD, menus, pause menu, results and leaderboard screens, tutorial prompts, localization strings, gamepad navigation. | Owns UI entities and `Assets/strings*.properties`; may write UI scripts. Does not change gameplay rules. | game-ui, project, scripting, testing | read, edit, shell, skate MCP | `scene.capture` at 16:9, 21:9 and 4:3 and in each language; a timeline that navigates every menu with the gamepad actions |
| `skate-technical-artist` | Look and sound: materials, textures and their import settings, shaders, post-processing, animation setup (controllers, masks, IK), audio buses and sources, performance budgets (LOD, quality settings). | Owns `Assets/Materials`, `Shaders`, `Animations`, `Sounds` settings. Does not change gameplay rules or level layout. | scenes, animation, audio, project, testing | read, edit, shell, skate MCP | captures before and after, `scene.run` frame times, `project.play` with `--record` for animation and audio timing |
| `skate-playtester` | Plays the game and reports what is broken or no fun; never fixes anything. Runs validate, every scene, the scripted timelines, `project.play` sessions; compares captures with the brief. | Read-only: no edit tool, and no operation of kind `edit` or `file` except captures. | testing, operations | read, shell, skate MCP (read and capture only) | n/a: its output is the report (pass/fail per check, contact sheets, log errors, frame times) |
| `skate-release-engineer` | Ship: export for each target, Android APK/AAB, Steam settings, multiplayer server build, icons and splash, the build checklist. | Owns export settings; never changes game content. | ship, project, testing | read, shell, skate MCP | `project.export` for each target, `project.play` of the exported build, validate with zero warnings |

Tool names differ per AI tool, so the manifest lists abstract capabilities (`read`, `edit`, `shell`, `mcp:skate`,
`mcp:skate:read`) and the renderer maps them: Claude Code frontmatter `tools: Read, Grep, Glob, Edit, Write, Bash,
mcp__skate__*`; Copilot frontmatter `tools: ['read', 'search', 'edit', 'runCommands', 'skate/*']`. "Read only"
for the playtester is enforced in two places: the tool list (no edit tool), and for MCP an allow-list of its query
and capture tools generated from the operation kinds (Claude Code allows `mcp__skate__<tool>` names one by one;
Copilot `skate/<tool>`). Shell access cannot be limited the same way, so the playtester's job text forbids
`skate op` with edit operations, and `--dry-run` is the documented way to try one. Each agent body is ≤ 60 lines and
starts with "Read these skills first", naming the `SKILL.md` paths, which works whether or not the tool can preload
skills (Claude Code's `skills` frontmatter field is used too where it exists; checked in slice CLI-5a).

The exact frontmatter of both formats is verified against each tool's documentation in slice CLI-5a; the sync test
checks every agent names existing skills and only capabilities the renderer knows.

## Pixel operations: screenshots, video, windowed play

Decision 3 removes the old no-window rule: **data operations stay headless** (CI runs them with no display), and
**pixel operations may open a window**. Three new operations let an agent see and play the game. They are ordinary
operations, so the CLI and the MCP server get them from the registry like any other (rule 15, parity guard).

This is separate from TLG-89 (a build-queue lane that lets herd agents run the engine's editor and game from source).
These operations are user-facing: they ship in the installed `skate` and `skate-mcp` and work in a game repo.

### Shared pieces

1. **Pixel flag.** `Operation` gets `needsDisplay: Boolean` (default false). The generated CLI and MCP docs mark
   those operations, and the CLI fails fast with a clear message ("needs a GPU and a desktop session") when no
   OpenGL 4.x context can be created. Every other operation keeps running with no display.
2. **Render host.** One hidden GLFW window, RHI device and renderer per session, created on first use and closed with
   the session. The MCP server is long-lived, so it keeps one window for all calls, not one per call. GL contexts are
   bound to a thread: the MCP server runs operations with `needsDisplay` on one dedicated render thread. The window is
   never shown for `scene.capture` and `scene.record`; it renders into an offscreen target at the requested size, so
   the desktop's resolution does not matter.
3. **Scene player.** The loop `scene.run` uses today (copy the scene through `ScenePlaySnapshot`, start it, update it
   with a fixed `dt`, destroy the copy) moves into a `ScenePlayer` that `scene.run`, `scene.capture` and
   `scene.record` share. Same copy, same seed, same timeline, so a capture shows the frame `scene.run` simulated.
   The session's scene is never changed, so these operations never leave edits to save.
4. **What is drawn.** The game's view, as an exported game draws it: the scene's active game camera, game UI on top,
   no editor gizmos, grids or selection. Options to choose the view:
   - `--camera <entity path>`: an entity with a camera component;
   - `--view x,y,z` with `--look-at <entity path>` or `--yaw/--pitch`, and `--fov`: a free camera for overviews;
   - `--ui false` hides the game UI.
5. **Input timeline.** Pressing game actions from outside, so an agent can drive the car, jump, open a menu. A JSONL
   file (or an inline JSON array) of events keyed by simulated frame (`scene.*`) or seconds (`project.play`):
   ```
   {"frame": 0,   "action": "Steer", "value": -0.5}
   {"frame": 60,  "action": "Jump",  "press": true}
   {"frame": 64,  "action": "Jump",  "press": false}
   {"t": 2.5,     "action": "Pause", "tap": true}
   ```
   Events name the project's input actions (Project Settings > Input), never raw keys, so one timeline works for
   keyboard and gamepad games. The engine side is a scripted input source that feeds the action map before input is
   sampled (INP slice). `scene.run` takes `--input` too.
6. **Output.** Files go to `Captures/<operation>/<scene>-<yyyyMMdd-HHmmss>/` in the project (git-ignored by the kit),
   or `--out <folder>`. Results list project-relative paths.
7. **Images in MCP results.** `OpResult` gains attachments (path and MIME type). The MCP server returns each PNG as
   an MCP `image` content block next to the JSON text, so the agent sees it without another call; an image over 1 MB
   is sent as a downscaled preview (the file stays full size). The CLI prints the paths; shell agents open the PNG
   with their file-read tool.
8. **Contact sheet.** One PNG with a grid of frames, each labelled with its frame number and time. Agents cannot
   watch a video, but they can read one image, so every multi-frame operation writes a sheet.
9. **Errors.** Every pixel operation reports script errors and warnings logged during the run (like `logs.list`), and
   the CLI exits non-zero when one was an error, so a capture doubles as a smoke test.

### `scene.capture` (kind `file`, needs display)

Renders one or more still frames of a scene copy.

| Option | Default | Meaning |
|---|---|---|
| `--scene` | default scene | Scene to play. |
| `--frames` | `1` | Frames simulated before the shot (let physics settle, let an animation reach a pose). `0` is the loaded state. |
| `--at` | none | Several shots in one run: comma-separated frame numbers (`0,60,120`); overrides `--frames`. |
| `--dt` | `1/60` | Seconds per simulated frame. |
| `--camera`, `--view`, `--look-at`, `--yaw`, `--pitch`, `--fov`, `--ui` | game camera, UI on | What is drawn (shared piece 4). |
| `--width`, `--height` | `1280`, `720` | Image size; the aspect ratio follows (UI designers capture 16:9, 21:9, 4:3). |
| `--input` | none | Input timeline (shared piece 5). |
| `--sheet` | on when several shots | Write a contact sheet too. |
| `--out` | `Captures/...` | Output folder. |

Result: `{ "shots": [{"frame", "path"}], "sheet", "stats": {as scene.run}, "errors": [], "warnings": [] }`.

### `scene.record` (kind `file`, needs display)

Records a video of a scene copy, rendered offline: the simulation steps at a fixed `dt` and every Nth frame is
rendered, so the result is the same on a slow and a fast machine, and recording can run faster or slower than real
time. No audio (an offline render has no real-time mix; `project.play --record` has the same limit in v1).

| Option | Default | Meaning |
|---|---|---|
| `--scene`, `--dt`, view options, `--input`, `--out` | as `scene.capture` | |
| `--seconds` / `--frames` | `10` s | Length, in simulated time. |
| `--fps` | `30` | Video frame rate: with `dt` 1/60, every 2nd simulated frame is rendered. |
| `--width`, `--height` | `1280`, `720` | Video size. |
| `--format` | `mp4` | `mp4` (H.264 through the video encoder, Question A), or `frames` (a numbered PNG sequence). |
| `--sheet` | `12` | Frames in the contact sheet, spread evenly over the clip. `0` for none. |
| `--keep-frames` | off | Keep the PNG sequence next to the mp4. |

Result: `{ "video", "frames", "sheet", "stats", "errors", "warnings" }`. When no encoder is available, the
operation still writes the frames and the sheet, and the result says why there is no mp4.

### `project.play` (kind `query`, needs display)

Plays the real game in a window, in real time. The scene operations play one scene copy at a fixed step; this one
shows what they cannot: scene changes, menus and pause, the real frame loop and its pacing, audio, saves, and the
code path of an exported game. It is the playtester's and release engineer's main tool, and a human can watch it.

- Runs the game player (the same entry point as an exported game) as a **child process**, so a crash or a hang never
  takes down the MCP server; the process is killed after `--seconds` plus a grace period.
- The player reads one automation file the operation writes: duration, start scene, input timeline (in seconds),
  capture times, log file. Without that argument the player behaves exactly as it does today.

| Option | Default | Meaning |
|---|---|---|
| `--scene` | default scene | Start scene. |
| `--seconds` | `30` | Play time, at most 600. |
| `--window` | `visible` | `visible` or `hidden` (a hidden window still renders; for agents on a shared desktop). |
| `--width`, `--height` | project setting | Window size. |
| `--input` | none | Input timeline with `t` in seconds. |
| `--shot-at`, `--shot-every` | none | Screenshots at these times, or every N seconds; a contact sheet of them. |
| `--record` | off | Record the session to mp4 at the window size (no audio in v1). |
| `--build <folder>` | none | Play an exported build instead of the project (release engineer). |

Result: `{ "exit": "ok" | "crash" | "timeout", "crash": stack or null, "errors", "warnings", "fps": {"avg",
"low1"}, "shots", "sheet", "video" }`. A crash or a logged error makes the CLI exit non-zero.

### Tests

Unit tests (the `test` lane): option parsing, timeline parsing and timing, output naming, contact-sheet layout,
encoder command line, the automation file, attachment encoding in MCP. GPU tests (the `testGpu` lane): a small
scene captured at two sizes with a known pixel at a known place; one 10-frame record to frames. `project.play` is
tested through its parts (automation file written and read, child process timeout); no test launches the game
window.

## Generation and the sync test

Rendered at project creation from the running engine's registries, so a new project always matches the engine that
created it. Nothing generated is checked into the engine repo except one golden copy (below).

- **Templates:** `src/main/resources/templates/ai/` holds the hand-written files, one folder per skill, with
  placeholders: `{{projectName}}`, `{{template}}`, `{{ops:physics,fracture}}`, `{{components:physics}}`,
  `{{scriptApi}}`, `{{templates}}`, `{{opIndex}}`.
- **Renderer:** `AiKit` (package `templates`, replaces `AiFiles`) owns the manifest (skill → template folder → op
  areas → component groups) and renders each placeholder from `EditorOperations.all`, `ApiIndex`,
  `ComponentRegistry` and `TemplateRegistry`. The operation tables reuse `CliDocs`'s table code, moved to the
  editor's operations package so the CLI docs and the kit render one way.
- **`AiKitSyncTest`** (CLI-owned, `src/test`) fails when:
  1. an operation area or an addable component maps to no skill, or to two;
  2. a hand-written template names an operation id (`` `entity.create` ``), a CLI command or a `ctx.` member that does
     not exist in the registries (stale prose);
  3. a placeholder does not resolve, a skill's frontmatter `name` differs from its folder, a description lacks
     `Use for`, or a rendered `SKILL.md` passes 200 lines (`AGENTS.md` 120);
  4. the golden copy `docs/ai-kit/` (the kit rendered for a project named `MyGame`) is stale. Like `CliDocsTest`,
     it rewrites the copy and fails, so the diff shows up in review. The copy also lets people read the kit on
     GitHub.
- **Generated script reference:** the same `ApiIndex` render replaces the hand-written `docs/scripting-api.md`,
  under the same kind of test (SCR slice).

## Updating existing projects

- `.skate/ai-kit.json` records the engine version that wrote the kit and a hash of every file it wrote.
- A new operation `project.updateAiFiles` (kind `file`; CLI alias `skate ai update <project>`; MCP tool generated as
  usual) renders the current kit and, per file:
  - not on disk: writes it;
  - on disk with the recorded hash (untouched): overwrites it;
  - changed by the user: leaves it, writes `<file>.new` beside it and reports it, unless `--force`.
  Files the kit no longer has are deleted only when untouched. The result lists written, kept and deleted files.
- The kit is engine-owned. Project-specific notes go in `GAME.md` (named in `AGENTS.md`'s table, never written by
  the kit), or in the user's own skills with any name not starting with `skate-`.
- `project.validate` warns when the kit is older than the engine (`ai-kit.json` version), so the agent runs the
  update. The editor gets a Project menu entry for the same operation (EDT slice).
- This is not data migration (GameEngine.md rule 8): the kit is regenerated whole, there is no upgrade path for old
  formats.

## Slices

Each slice is under 50 files and within one domain plus at most one other. CLI-5a comes first; the prose and agent
slices depend on its placeholders and manifest. The pixel slices (CLI-5c to CLI-5e) can run in parallel with the kit
slices.

| Slice | Owner | Content | Depends on |
|---|---|---|---|
| CLI-5a | CLI (SMP reviews `templates/`) | `AiKit` renderer and manifest (skills, agents, capability mapping per tool), placeholders from the registries, `CliDocs` table code shared, `AiKitSyncTest`, golden `docs/ai-kit/`, `.skate/ai-kit.json`, MCP config files, `.gitignore` entries; today's three files ported as they are (new layout, stub skills and agents). Verify the tool table and both agent frontmatter formats against current docs. | approval |
| CLI-5b | CLI | `project.updateAiFiles` op and `skate ai update` alias, `ops --grep` search (CLI, and a query op for MCP), validate warning for an old kit, `CliMcpParityGuardTest`. | CLI-5a |
| SMP-a, SMP-b | SMP | Prose for the ten skills (five per slice), the `AGENTS.md` hub, `CLAUDE.md`, the Copilot file. Each skill has a worked example the sync test checks (operation ids, ctx members). | CLI-5a |
| SMP-c | SMP | The six agent bodies (job, boundaries, skills to read, how they check their work, report format). | CLI-5a, SMP-a/b |
| SCR | SCR | Doc strings on every script API member that lacks one (they flow into `{{scriptApi}}`); `docs/scripting-api.md` generated with a sync test; script errors during `scene.run` are reported (CLI makes the exit code non-zero). | CLI-5a for the placeholder |
| INP | INP | Scripted input source: an input timeline feeds the project's action map before sampling; timeline format and parser (shared with CLI). | none |
| REN | REN | Offscreen render of a scene from a game camera or a free camera into a render target at a given size, game UI on, no editor overlays, usable without the editor UI (for the render host). | none |
| CLI-5c | CLI | Pixel framework: `needsDisplay`, render host (hidden window, MCP render thread), `ScenePlayer` shared with `scene.run`, `--input` on `scene.run`, `OpResult` attachments and MCP image content, contact sheet; `scene.capture`. | INP, REN |
| CLI-5d | CLI | `scene.record`: offline recording, frame sequence, contact sheet, video encoder interface and the encoder chosen in Question A. | CLI-5c, Question A |
| CLI-5e | CLI + owner of the game player entry point (per TLG-85) | `project.play`: automation file read by the game player, child process with timeout, screenshots, `--record`, `--build`; crash and log capture. | CLI-5c, CLI-5d for `--record` |
| TLG | TLG | Ship `skate` and `skate-mcp` launchers in the editor's distribution and put them on the PATH; verify engine defaults resolve from an installed CLI outside the repo. (Separate from TLG-89.) | none |
| EDT | EDT | Wizard: AI files on by default, checkbox kept; Project menu "Update AI files" through `project.updateAiFiles`; strings. | CLI-5b |
| QA | QA | Kit eval before CrashBang starts: fresh agents with only the installed engine and an empty folder, three briefs (a marble run, a small racer, a menu with saves), with and without delegating to the kit's agents; record where they got stuck; gaps become tasks. | all above |

## Decisions (revision 1 questions, answered 2026-12-14)

1. **AI tools (lead):** skills in `.claude/skills/` only; `AGENTS.md` is the hub that points every other tool at them.
2. **User-side agents (human):** several agents, each with a clear job and tool list, for Claude Code
   (`.claude/agents/`) and Copilot (`.github/agents/`); knowledge stays in skills and the agents read them. Section
   "User-side agents" proposes six.
3. **Windows (human):** the CLI may open windows, take screenshots and record videos. Data operations stay headless
   for CI; pixel operations may open a window. Section "Pixel operations".
4. **AI files on by default (lead),** the checkbox kept.
5. **PATH (lead):** the editor install puts `skate` and `skate-mcp` on the PATH; the MCP config runs them with no
   path.

6. **Video encoder (human, Question A):** `ffmpeg` from the PATH; without it, the PNG frames and the contact sheet,
   and the result says the mp4 needs ffmpeg.
7. **Agent set (human, Question B):** the six agents of section "User-side agents".

## Notes from CLI-5a

- **Tool formats verified (2026-12-14).** Claude Code agents: `name`, `description`, `tools` (comma-separated,
  `mcp__skate__*` wildcard or one `mcp__skate__<tool>` per tool) and `skills` (YAML list, preloaded into the agent).
  Copilot agents (`.github/agents/*.agent.md`): `name`, `description`, `tools` as a list of aliases (`read`,
  `search`, `edit`, `execute`) and `skate/*` or `skate/<tool>`. The shell alias is `execute`, not `runCommands`.
  Copilot also reads `AGENTS.md` and a root `CLAUDE.md`; Claude Code subagents load `CLAUDE.md` (so the hub too).
- **Kit manifest path:** `.skate-ai-kit.json` at the project root, not `.skate/ai-kit.json`: the editor's managed
  `.gitignore` ignores `.skate/`, so the hashes would not reach a fresh clone and every file would look changed.
- **Placeholders:** `{{ops:<area or id>,...}}`, `{{components:<group>,...}}`, `{{scriptApi}}`, `{{templates}}`,
  `{{opIndex}}`, `{{projectName}}`, `{{template}}`; the hub adds `{{skills}}` and `{{agents}}`, a skill
  `{{references}}`, an agent body `{{skillsToRead}}` and `{{agentRules}}` (`agents/common-rules.md`). An unknown
  placeholder fails the render.
- **Component catalog:** the engine's addable `ComponentType`s only (a game's own components are registered at
  run time and would make the golden copy depend on test order); fields from `ComponentValues.fields`, defaults from
  two fresh instances (a value that differs between them, such as an id, shows as `-`), descriptions from the English
  `component.<Type>.<field>.tooltip` strings.
- **Golden copy:** `docs/ai-kit/`, with a leading `.` in a path written as `_` (`_claude/skills/`), so the engine
  repository's own AI tools do not load the kit's skills and agents as theirs.
- **CLI commands in the kit** are checked by `AiKitCommandsTest` in `tools/cli` (the root test cannot see
  `CliArguments`); the read-only MCP session tools by `AiKitToolsTest` in `tools/mcp`.

## Notes from CLI-5b

- **Operations:** `project.updateAiFiles` (kind `file`, option `force`; CLI alias `skate ai update <project>
  [--force]`) runs `AiKitUpdater` (package `templates`); `operations.search` (kind `query`, options `query`, `area`;
  MCP tool `operations_search`) shares `OperationSearch` with `skate ops --grep <words>`. Every word must appear in
  the id, the description or an option, case-insensitive; matches in the id rank first. The new area `operations`
  belongs to the `skate-operations` skill.
- **Manifest:** `.skate-ai-kit.json` also records `projectName` and `template`, so an update renders `{{template}}`
  again. A kit with no manifest (the AiFiles kit) takes the template from its `AGENTS.md` ("created from the `x`
  template"), else `empty`, and all its files count as changed by the user (they get `.new` files).
- **Update rules as built:** a file that already matches the current kit is left as it is and recorded; a kept file
  keeps its old recorded hash, so it still counts as changed next time; copying the `.new` content over the file makes
  the next update record it and delete the `.new` file. `force` overwrites changed files but never deletes a changed
  file the kit dropped. Manifest paths outside the project are ignored.
- **Validate:** warns when the manifest's `engineVersion` is older than the engine (numbers compared one by one), when
  the manifest cannot be read, or when the old kit's `skate-project` skill exists with no manifest.

## Notes from CLI-5c

- **Render host:** `RenderHost` (interface, `editor/operations`) and `GlRenderHost` (`editor/capture`, outside the
  operations folder, whose guard forbids windowing and AWT imports). The host is a hidden `Window` (the only class the
  RHI guard lets create a GL device) and a full `Engine` that opens the project with the editor's `ProjectManager`,
  so assets load for real; the session's scene reaches it as a `ScenePlaySnapshot`, so unsaved edits show. Unsaved
  project settings (input actions, render settings) do not: the host reads the project file. The host never calls
  `closeProject` (it saves dirty scenes); it destroys its engine. All GL work runs on the host's own thread, so the
  MCP server needs no render thread of its own. Headless sessions (`headlessEditorSession`) get a `GlRenderHost`;
  the editor's own session has none (a second engine would rebind the process's GL statics), so `scene.capture`
  fails there with a message.
- **ScenePlayer:** shared loop, two worlds. `HeadlessPlayWorld` (`scene.run`): `InputSystem.update(dt)`, then
  `copy.update(dt)`, then the scripts. The host's world runs `Engine.update(dt)` with `runtimePlaying` (systems,
  physics, scripts and rendering, as the exported game), waits for scripts to compile before frame 1, and draws
  frame 0 as an edit-mode frame (`dt` 0). The timeline starts after frame 0, so its frame 0 is the first step.
- **Headless scripts do not read the timeline:** `SceneScripts` builds its `ScriptingSystem` with the default
  `ScriptServices` (no-op input). `scene.run --input` steps the input system, so native components see it; scripts
  only in `scene.capture`. Routing it needs a `services` parameter on `SceneScripts` (SCR).
- **Result:** `OpResult.Ok` gained `attachments` (the MCP image content) and `hasErrors` (the CLI prints the result
  and exits 1; the MCP result is `isError`). The MCP tool attaches the sheet when there are several shots, else the
  shot, so a 10-shot capture does not send 10 images. Output folder `Captures/capture/<scene>-<yyyyMMdd-HHmmss>`
  (`-2`, `-3` when taken in the same second). Option names are the operation's parameters, so `--lookAt`, not
  `--look-at`.
- **PNG and sheet** use Java2D on in-memory images (`CaptureImages`), no window; the MCP preview halves an image until
  it is at most 1 MB.

## Notes from CLI-5d

- **Same host call.** `scene.record` reuses `RenderHost.capture`: `CaptureRequest` gained `framesDir`, `sequence`
  (`frame-%05d.png` by shot index from 0, the numbered input ffmpeg reads) and `sheetShots` (the sheet's subset). The
  host keeps only the sheet's frames in memory; the others go straight to disk.
- **Which frames.** Video frame k shows the simulated frame closest to k / fps seconds, from 0 to the last frame
  (`CaptureOps.videoFrames`); `fps` may not exceed 1/dt, so no simulated frame is shown twice. `--seconds 10` at 30 fps
  is 301 frames (0 to 600). The sheet spreads `--sheet` frames from the first to the last.
- **Encoder.** `VideoEncoder` with `FfmpegEncoder` (Question A): ffmpeg (`ffmpeg.exe`, `.cmd`, `.bat` on Windows)
  looked up on the PATH at each call, so a long-lived MCP server sees an ffmpeg installed after it started. H.264
  yuv420p, odd sizes padded to even, `-nostdin`, 30 min timeout. The session's `videoEncoder` is settable (tests use
  a fake). Without ffmpeg, or when ffmpeg fails, the result has `"video": null` and a `videoNote` saying why, the
  frames are kept, and the call is not an error (only logged errors fail it).
- **Result:** `{ "video", "videoNote"?, "frames": {"folder", "pattern", "count"} | null, "fps", "seconds", "sheet",
  "stats", "errors", "warnings" }`; `frames` is null once the mp4 exists and `--keepFrames` is off. Output in
  `Captures/record/<scene>-<time>/` (`video.mp4`, `sheet.png`, `frames/`). The MCP tool attaches the sheet only.

## Notes from CLI-5e

- **Child process.** `project.play` runs the game through the session's `GamePlayer` (interface in
  `editor/operations`; `ProcessGamePlayer` in `editor/capture`, which also draws the contact sheet with Java2D).
  Headless sessions get one; the editor's own session has none and the operation says so. The game's stdout and
  stderr go to files; on a timeout the game and every process it started are killed.
- **What it plays.** With `--build`, a folder (on Windows its one top-level `.exe`, else `skate-game.jar`, else its
  only `.jar`), a `.jar` (run with the tool's own Java) or an `.exe`. Without it, `project.export` with the host's
  desktop target, the jar launcher and no compression, into `.skate/play/build`, **not saved first**: the game plays
  the project as saved on disk, and the result warns when the session has unsaved changes.
- **Automation file** (`PlayAutomation`, path in the environment variable `SKATE_PLAY_AUTOMATION`): version, seconds,
  start scene by name, window visible/hidden, width/height, the input timeline as a JSON array (`t` keys only; a
  `frame` key fails the call), `logFile` (JSONL `{"t","level","source","message","stack"?}`, source `crash` for the
  uncaught exception) and `frameTimesFile` (one dt in ms per line). The player creating `logFile` is the
  acknowledgement: such a game is killed only after seconds + 30 s (then `exit: timeout`); a build that never
  creates it does not read the file and is stopped after seconds + 5 s (`exit: ok`, with a warning listing the
  options it ignored). Without the log, stderr stands in for it (`WARNING:` lines are warnings, stack lines are
  dropped).
- **Screenshots and video** need no player change: the player's `RunCapture` (REN-103) reads
  `SKATE_RUN_CAPTURE_DIR/_SHOTS/_FPS` and writes `shot-<t>s.png` and `frames/frame-<ms>.jpg` (at most 30 fps). The
  JPEG frames are resampled to a constant rate (`seq-%05d.jpg`, each frame held until the next) and encoded by the
  session's `VideoEncoder` (ffmpeg). Shots not taken are listed in `missedShots`.
- **Crash:** a non-zero exit (not killed) or a `crash` log entry. The report is the crash entry, else stderr from
  `Exception in thread`, else the new `hs_err_pid*.log` in the build folder, else the exit code with stderr's tail.
- **Result:** `{ "exit", "exitCode", "crash", "errors", "warnings", "fps": {"avg","low1"} | null, "frames",
  "seconds", "shots": [{"t","path"}], "missedShots"?, "sheet", "video"?, "videoNote"?, "videoFrames"?, "logs":
  {"log","stdout","stderr"}, "build", "automationRead", "unknownActions"? }` in `Captures/play/<scene>-<time>/`.
  The MCP tool attaches the sheet, or the only shot. A crash, a timeout or a logged error fails the call.
- **Player side (TLG, `engine/launcher`):** reading the automation file is the launcher owner's slice; until it
  lands, `project.play` works with the current player (shots, video, crash and stderr capture) and reports the rest
  as not applied.

## Questions for the human (answered)

A. **How does `scene.record` (and `project.play --record`) encode mp4?** The engine has no video encoder today.
   - **(Recommended)** Use `ffmpeg` when it is on the PATH; without it, write the PNG frames and the contact sheet
     and say in the result that the mp4 needs ffmpeg. No new dependency, best quality and speed; agents mostly read
     the contact sheet anyway, the mp4 is for people.
   - Bundle a pure-Java H.264 encoder (JCodec, about 1 MB): mp4 always works, but encoding is slow (a few frames
     per second at 720p) and the quality is lower.
   - Ship an ffmpeg binary with the editor install: always works and fast, but adds about 80 MB and ffmpeg's
     LGPL/GPL licence terms to the distribution.

B. **Is the agent set right?** Proposed: gameplay programmer, level designer, UI designer, technical artist (look
   and sound), playtester (read-only), release engineer.
   - **(Recommended)** These six.
   - Five: drop the release engineer (the main session ships with the `skate-ship` skill).
   - Seven: split the technical artist into a technical artist (look, animation) and a sound designer.
