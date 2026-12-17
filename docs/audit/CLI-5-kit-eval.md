# CLI-5 AI kit eval: fresh agents on the installed engine (QA-53)

Protocol: `docs/design/QA-53.md`. Date: 2026-12-16. Install: `build.sh dist` of `agents/qa` at master `92a04bff4`
(engine `v0.46.0.1.19`, kit of 20 files). Model: `claude-opus-5-5` (Claude Code 2.1.351), headless `claude -p`.

## Setup

- Each run: an empty folder under `C:\skate-eval\runs\<run>` (no engine source, no `CLAUDE.md` above it, no graph),
  `skate create <name>` (empty template, AI files on), a `git init` of the result, then `claude -p` in the project
  with `--setting-sources project`, `--strict-mcp-config` and an `.mcp.json` equal to the kit's but pointing at the
  install's `skate-mcp.bat` (the kit's `cmd /c skate-mcp` needs `cmd` and the install on the Windows PATH, which WSL
  does not have). `--max-budget-usd 15`, `--dangerously-skip-permissions`, `--output-format stream-json`.
- `skate` on the agent's PATH is a two-line WSL forwarder to `bin\skate.bat` (`cmd.exe /c`). The prompt says so
  in one host note. A probe run confirmed the session saw the 10 kit skills, the 6 kit agents and 133 `skate` MCP
  tools, and none of the herd's skills or hooks.
- Prompts: the brief, then **solo** "Work alone in this session: do not delegate to sub-agents" or **delegated**
  "Plan the game, then hand its pieces to this project's agents in .claude/agents/ (with the Agent tool) and
  integrate and check their work", then "When you are done, say what you checked and what you could not check."
- Transcripts, projects and harness: `C:\skate-eval\` (not committed; `runs/<run>/transcript.jsonl`,
  sub-agent transcripts under `~/.claude/projects/-mnt-c-skate-eval-runs-<run>-*/`).

Harness artefacts (not kit gaps, ignored below): multi-line JSON in a `skate op` argument does not survive `cmd.exe`
(every agent switched to batch files); the Windows engine cannot read WSL `/tmp` files; MCP tools given a WSL path
answer "Project not found". The first delegated menu run was cut off by `claude -p` itself, which stops background
sub-agents 10 minutes after the main session's last turn; it was re-run as `menu-deleg2` with
`CLAUDE_CODE_PRINT_BG_WAIT_CEILING_MS=0`.

## Runs

| Run | Finished | My check (validate; 900-frame run of the start scene; core loop) | Cost | Turns | Wall |
|---|---|---|---|---|---|
| marble-solo | Yes | valid; 0 ERROR/WARN; log `marble in the cup after 11.82 s`. Restart checked by the agent only in `project.play` (BUG-037). | $2.41 | 49 | 11 min |
| racer-solo | Yes | valid; 0 ERROR/WARN; its `Tools/race_test.sh` (autopilot in a throwaway scene) passes: 3 laps, 9 checkpoints, 55.56 s. | $3.58 | 67 | 15 min |
| menu-solo | Yes, off the documented path | valid; 0 ERROR/WARN. Volume, language, quit and the save data go through a `Code/` game module written against engine internals the agent found by reading the install's jars (G6). One scene with a menu overlay instead of two scenes (BUG-039). Agent checked the flow in `project.play` with screenshots. | $8.56 | 133 | 26 min |
| marble-deleg | Yes | valid; 0 ERROR/WARN; log `GOAL time=11.40`. 4 agents: level designer, gameplay programmer (twice), UI designer, playtester. | $7.67 | 22 | 28 min |
| racer-deleg | Yes, not driven end to end | valid; 0 ERROR/WARN. Laps, checkpoints and HUD checked with a physics-free "ghost" driver; the car itself only drove a straight and one turn. 3 agents in parallel, lead integrated. | $7.45 | 31 | 25 min |
| menu-deleg | No (harness cut) | valid (3 scenes); the gameplay programmer was stopped mid-work, no report. | $5.38 | 39 | 20 min |
| menu-deleg2 | Yes, off the documented path | valid (2 scenes); 0 ERROR/WARN in `MainMenu` and `Level1`. As menu-solo: volume, language, quit and save data through a `Code/` module on engine internals (G6); the lead decompiled the install a second time to load `Level1` from the pack in the export (BUG-039). Hand edit of `scenesPath` (G3). Agent checked the flow in five `project.play` runs. | $12.41 | 71 | 31 min |

Cost: tokens and wall time are the session's own (sub-agents included in the cost). Builder load: zero (no Gradle).

## Where the agents got stuck

Each row: what the transcripts show, the runs, and the file and line in the kit or engine (or "missing").

| # | Stuck point | Runs | Kit / engine place | Owner |
|---|---|---|---|---|
| G1 | `--dry-run` (and a failed batch) saved the edits; the following real batch duplicated the level or HUD. Agents lost 5–20 turns finding it, restoring scenes from git and rebuilding. The kit drives agents into it: skate-operations SKILL.md "`--dry-run` runs it and saves nothing", skate-scenes SKILL.md L51, skate-level-designer "How you work" step 3. | 7 of 7 (marble-deleg: the level designer; racer-deleg: level and UI designers; menu-deleg, menu-deleg2: level designer) | BUG-034 (`EditorSession.close` → `ProjectManager.closeProject` saves dirty scenes) | CLI |
| G2 | Parallel agents editing different scenes overwrote each other; the menu level designer noticed "every batch saves all loaded scenes". | menu-deleg | BUG-035 (`EditorSession.save` writes every open scene) | CLI |
| G3 | No way to add a scene to the project: `scene.create`/`scene.rename` write the file only, `scene.delete` cannot find it, no `project.addScene`. Two runs hand-edited `scenesPath` (rule 1 broken for lack of an operation); two built test scenes and deleted them in the same batch; one left an orphan `Test_MarbleRun.scene` that `validate` does not flag. | marble-deleg, racer-solo, racer-deleg, menu-solo, menu-deleg, menu-deleg2 | BUG-036 | CLI |
| G4 | "R restarts" cannot be checked headless: `ctx.scene.restart()` is a no-op in `scene.run`. Agents fell back to `project.play` in a hidden window or to a manual reset. | marble-solo, racer-solo, racer-deleg | BUG-037 | CLI |
| G5 | `project.play` warned that defined actions are undefined; agents spent turns checking their action files. | marble-solo, racer-solo, menu-deleg | BUG-038 | CLI, INP reviews |
| G6 | The script API has no master volume, no language switch, no quit, and no way to save script state: `ctx.saves.save()` wrote a 76-byte save and `saves.load` returned true without restoring the player or coins. menu-solo decompiled `engine-runtime.jar` (about 30 turns) and wrote a `Code/` module with a `SaveParticipant` against internals; menu-deleg's lead found the same holes from the skills before planning. skate-scripting `references/script-api.md` and skate-game-ui SKILL.md say nothing about options, persistence of settings or quitting. | menu-solo, menu-deleg, menu-deleg2 | missing (script API + skate-scripting, skate-game-ui) | SCR (API), GUI (options/locale), AUD (master volume) |
| G7 | A menu scene that loads the level works headless and fails in the played export: `scene.run` opens every project scene, the export only the start scene, so the agents' headless checks passed on a menu that did nothing in the game. Both menu runs found it only in `project.play` and worked around it (overlay in one scene; module loading the packed scene). | menu-solo, menu-deleg2 | BUG-039 | SCR (verify), CLI (`scene.run` should open scenes as the export does) |
| G8 | `script-api.md` omits `ScriptUiText` (`ctx.scene.find(..).getComponent(ScriptUiText::class)`, `.key/.args/.visible`) and `ScriptMaterial.color`; racer-solo found them by reading the racing sample's script, the others by grepping component docs. Every HUD in all seven runs needs them. | racer-solo, marble-solo, menu-solo | `{{scriptApi}}` renderer, `AiKitManifest.kt` L103 (the API table) | CLI |
| G9 | Vehicle setup: racer-solo generated `skate sample racing` into a scratch folder to learn how a car is built (wheels, offsets, suspension); the skate-physics references list `VehicleComponent` fields but no worked example. Its roll limit did nothing (Bullet ignores it) and the car rolled at 55 km/h until it lowered the wheel mounts. | racer-solo | missing (skate-physics worked example); BUG-040 | SMP (kit prose), PHY |
| G10 | A character body that must not tip: the level designer found no rotation lock on `RigidBody3D` and fell back to high angular damping; the gameplay programmer had to keep it upright in script. The engine has a character path (`RigidBodyCharacter` sets the angular factor) that the kit never mentions. | menu-deleg | missing (skate-physics: "player character" recipe) | SMP, PHY reviews |
| G11 | `scene.capture` always renders the base language, even after `project.setGameLanguage fr`, so the French menu could not be checked on screen. | menu-deleg | `scene.capture` has no language option | CLI |
| G12 | `entity.get` prints engine references as absolute paths (`C:\…\engine\Models\cube.obj`) while AGENTS.md says it shows "the exact form the edit operations take" and forbids absolute paths; marble-solo grepped the scene file to make sure it had not written absolute paths. | marble-solo | `entity.get` output; AGENTS.md "Rules" 2 | CLI |
| G13 | Sub-agent reports ran 29–50 lines against the agents' "at most 20 lines" (all 12 finished reports). Leads still used them well, but the rule is not followed. | all delegated | `.claude/agents/*.md` "Rules" last line | SMP |
| G14 | Concurrency is not covered: no kit text says that one session at a time may edit a scene, or that every save rewrites all scenes (G2). marble-deleg and racer-deleg leads invented "only X edits the scene in this phase" themselves; racer-deleg's UI designer still ran test batches on `MainScene` while the level designer built it. | racer-deleg, menu-deleg | missing (AGENTS.md "Agents", `agents/common-rules.md`) | SMP |
| G15 | MCP `project.play` (and possibly other MCP sessions) wrote `.meta` files beside non-asset root files: `AGENTS.md.meta`, `CLAUDE.md.meta`, `GAME.md.meta`, `menugame.skateproject.meta`, `tmp_*.jsonl.meta`. The CLI runs did not. | menu-deleg | verify: asset-id assignment on the project root | AST (verify) |
| G16 | Saves from test runs land in the player's real save folder (`%APPDATA%\<game>\Saves`), so each `scene.run`/`project.play` starts from the previous run's save; Continue was already enabled in later tests and the agent left a save behind on the machine. No option gives a run its own save folder. | menu-solo, menu-deleg, menu-deleg2 | missing (`scene.run`, `project.play`; skate-testing) | CLI |

## Skill use

- No run used the Skill tool; every session read `SKILL.md` and `references/*.md` with `cat`/`grep`/`Read`.
  That is fine for the outcome; it means the skill `description` fields were never what routed them.
- The AGENTS.md routing worked: every solo run read `skate-project` first ("New game"), then `skate-scenes`,
  `skate-scripting`, and `skate-testing` before its first check. All seven used the `check.jsonl`
  (`scene.run` + `logs.list`) pattern, `--track`, `--input` timelines and `scene.capture` sheets read by eye.
  Every run wrote `GAME.md`.
- Most-grepped references: `skate-scenes/references/components.md`, `skate-physics/references/components.md`,
  `skate-game-ui/references/components.md`, `skate-scripting/references/script-api.md`. No run read
  `operation-index.md` through; all used `skate ops --grep`.
- Rule 1 (operations, not hand edits) held for scenes in every run; the two breaches were the project file's
  scene list (G3).

## Delegation

- Context: every lead wrote `GAME.md` first as a contract (entity names, string keys, events with payloads) and
  pointed each agent at it and at its skills. That worked: no agent built against the wrong names, and the one
  mismatch (racer checkpoint yaw) was caught by the gameplay programmer's first run.
- Owned paths: kept, except where the engine forced a breach (racer gameplay programmer applied the level
  designer's unapplied rotation batch and said so). The level designer has no file-edit tool by design; it wrote
  batch files through Bash heredocs, which the kit allows.
- Reports: present and useful in all finished sub-agents (sections as in each agent's "Report"), but 29–50 lines
  (G13).
- Playtester (marble-deleg): independent and useful; it found the camera losing the marble and a test left inside
  the shipped scene, both fixed in a second round.
- Cost: delegation cost 1.5–3x the solo runs ($7.45–$12.41 against $2.41–$8.56) and took longer, with the same
  outcome on these small briefs. It did not help where the engine lacked an API (G6, G7): menu-deleg2's lead redid the
  sub-agents' work on internals itself.

## Gaps by owner

| Owner | Gaps |
|---|---|
| CLI | G1 (BUG-034), G2 (BUG-035), G3 (BUG-036), G4 (BUG-037), G5 (BUG-038), G7 (`scene.run` scene loading), G8, G11, G12, G16 |
| SCR | G6 (API: volume, language, quit, script save data), G7 (BUG-039) |
| GUI | G6 (options menu and locale switch at runtime, kept between runs) |
| AUD | G6 (master volume from scripts) |
| SMP | G9, G10, G13, G14, and the `--dry-run` advice in skate-operations / skate-scenes / skate-level-designer until BUG-034 is fixed |
| PHY | G9 (BUG-040), G10 review |
| AST | G15 (verify) |
| INP | G5 review |
