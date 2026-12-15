# CLI-5: Project AI kit

Status: design note, awaiting approval. No code changes until it is approved.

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
- **The agent cannot see the game.** No operation renders a frame to a PNG. `scene.run` prints engine stats only.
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
  by everyone else through the `AGENTS.md` table. No mirrored copies (`.agents/skills/` for Codex would be a second
  copy to keep in sync; Question 1).
- **MCP config:** `.mcp.json` and `.vscode/mcp.json`, both running `skate-mcp` from the PATH (Question 5).

## The kit

### Files written into a project

```
AGENTS.md                              hub: what a Skate project is, rules, how to work, skill table   (≤ 120 lines)
CLAUDE.md                              @AGENTS.md
.github/copilot-instructions.md        pointer to AGENTS.md
.mcp.json, .vscode/mcp.json            skate-mcp server entry
.claude/skills/skate-<topic>/SKILL.md  ten skills below                                                (≤ 200 lines each)
.claude/skills/skate-<topic>/references/*.md  generated tables, read on demand
.claude/agents/skate-playtester.md     optional, Question 2
.skate/ai-kit.json                     kit manifest: engine version, file list and hashes (for updates)
```

`AGENTS.md` keeps today's layout and rules sections, and gains:

- **How to work** (from the Unity skill): use `skate` in a shell, the MCP tools when the client has no shell; find
  an operation with `skate ops --grep <words>` instead of guessing; `--dry-run` first for edits on a scene you have
  not inspected; after every change `skate validate .`, and for gameplay `skate run . --frames <n>` plus
  `skate op logs.list .` with zero errors; the editor overwrites hand edits while it has the project open, so edit
  project data through operations, not by hand.
- **The skill table:** name, path, "read when".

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
| `skate-testing` | Testing a game headless: validate, `scene.run` with frames and a fixed `dt`, project seed for repeatable runs, `logs.list`, a scripted smoke test per scene, checking a change really fails a test before trusting it (from the Godot skill), and later screenshots. | `project.validate` checks; `scene.run` and `logs.list` options. |

Input is not its own skill: actions and bindings are project settings (`skate-project`) and are read from scripts
(`skate-scripting`). Every operation area maps to exactly one skill; the sync test enforces it.

### User-side agents

Skills carry knowledge; an agent is worth adding only where a separate context helps. One candidate:
**`skate-playtester`** (Claude Code `.claude/agents/`, Copilot `.github/agents/`): runs `validate`, `scene.run` over
every scene, reads the logs, and returns a short pass/fail report, so long engine logs never fill the main agent's
context. Other roles (level designer, UI designer) add nothing that a skill does not already give. Question 2.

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

Each slice is under 50 files and within one domain plus at most one other. `CLI-5a` comes first; the prose slices
depend on its placeholders.

| Slice | Owner | Content | Depends on |
|---|---|---|---|
| CLI-5a | CLI (SMP reviews `templates/`) | `AiKit` renderer and manifest, placeholders from the registries, `CliDocs` table code shared, `AiKitSyncTest`, golden `docs/ai-kit/`, `.skate/ai-kit.json`; today's three files ported as they are (the new layout with empty skill stubs). Verify the tool table above. | approval |
| CLI-5b | CLI | `project.updateAiFiles` op and `skate ai update` alias, `ops --grep` search (CLI and an MCP `ops.search`-style query op), validate warning for an old kit, `CliMcpParityGuardTest`. | CLI-5a |
| SMP | SMP | Prose for the ten skills, `AGENTS.md` hub, `CLAUDE.md`, Copilot file; two slices of five skills. Each skill has a worked example that the sync test checks (operation ids, ctx members). | CLI-5a |
| SCR | SCR | Doc strings on every script API member that lacks one (they flow into `{{scriptApi}}`), `docs/scripting-api.md` generated with a sync test; `scene.run` reports script errors and a failing run exits non-zero (with CLI for the exit code). | CLI-5a for the placeholder |
| TLG | TLG | Ship `skate` and `skate-mcp` launchers in the editor's distribution and put them on the PATH (Question 5); verify engine defaults resolve from an installed CLI outside the repo. | none |
| EDT | EDT | Wizard: AI files on by default (Question 4); Project menu "Update AI files" through `project.updateAiFiles`; strings. | CLI-5b |
| REN + CLI | REN, CLI | `scene.capture`: render one frame of a scene to a PNG with a hidden window (Question 3). | Question 3 |
| QA | QA | Kit eval before CrashBang starts: fresh agents with only the installed engine and an empty folder, three briefs (a marble run, a small racer, a menu with saves); record where they got stuck; gaps become tasks. | all above |

## Questions for the human

1. **Which AI tools does the kit target?**
   - **(Recommended)** Claude Code, GitHub Copilot and any `AGENTS.md` reader (Codex, Cursor, Gemini CLI, OpenCode):
     skills in `.claude/skills/` only, and `AGENTS.md` tells the other tools where to read them.
   - Same, plus a mirrored copy in `.agents/skills/` so Codex loads the skills natively (two copies per project; the
     sync test keeps them equal).
   - Claude Code only.
2. **Should the kit ship user-side agents as well as skills?**
   - **(Recommended)** One agent, `skate-playtester`, that runs the headless checks and returns a short report; all
     other knowledge stays in skills.
   - Skills only, no agents.
   - Several agents (playtester, level designer, UI designer).
3. **May an operation open a hidden window to render a screenshot?** The CLI must never need a window (CLI rules), but
   without pixels the agent cannot check what the game looks like.
   - **(Recommended)** Yes, one opt-in operation, `scene.capture`, with a hidden window that is never shown; every
     other operation stays windowless, and `scene.capture` fails with a clear message on a machine without a GPU.
   - No: the agent works without screenshots; the human checks the look.
4. **Should New Project write the AI files by default?** Today they are opt-in.
   - **(Recommended)** On by default, with the checkbox kept to turn it off.
   - Keep opt-in.
5. **How does a game repo find `skate` and `skate-mcp`?**
   - **(Recommended)** The editor install puts both launchers on the PATH; the kit's MCP config runs `skate-mcp`
     with no path, so the files work on any machine.
   - The kit writes the absolute install path into `.mcp.json` (works without PATH changes, breaks when the repo moves
     to another machine).
