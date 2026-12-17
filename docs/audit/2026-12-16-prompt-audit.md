# /doctor prompt-audit: Skate herd Claude Code configuration (2026-12-16)

## Scope and assumptions

- **Project root:** `/mnt/c/workspace/kotlin/skate`. Git history was usable (git 2.53; no symlinks; no include, mailmap or worktree settings in `.git/config`).
- **Target model:** Claude Opus 5.5 for every file. No agent or skill pins its own model.
- **Audited:**
  - `.claude/agents/*.md` (20 subagents);
  - `.claude/skills/herdr-dispatch/SKILL.md` and `.claude/skills/integrate-round/SKILL.md`;
  - `~/.claude/skills/{find-skills,install-anti-slop,task-observer}/SKILL.md` (user scope: an edit there affects every project);
  - `docs/ai-kit/{CLAUDE,AGENTS}.md` and `src/main/resources/templates/ai/{CLAUDE,AGENTS}.md`.
- **Not present:** a root, ancestor, managed-policy or `~/.claude` CLAUDE.md; any rules/, commands/ or output-styles/ folder under `.claude` or `~/.claude`.
- **Not audited:**
  - the 14 claude.ai-synced skills in `~/.claude/skills/synced/` (each sync overwrites them);
  - plugin skills (none load in this project: the project settings disable every installed plugin).
- **Generated files:**
  - `.claude/agents/<name>.md` is generated from `.github/agents/<name>.agent.md` by `tools/herdr/sync-agents.sh`. The generated file adds a "Do not edit" header line, so its line numbers are one higher than the source's.
  - `.claude/skills/*` mirrors `.github/skills/*`.
  - **Every edit below goes to the `.github/` source, followed by `tools/herdr/sync-agents.sh`.** Both paths are given for each hunk.
- **Shared blocks:** the 18 domain agents share identical blocks (Ground rules, Build & test, herdr protocol, Task observations, graphify; checked by grep across all files). They were read in full in `skate-render` and `skate-integrator`; every agent's own section was read in full.
- .env files, credential files, private keys, and a coding agent's settings and MCP files are outside this audit, so a prompt or model ID kept in one may not have been checked.

## Summary

The files fit current models well. No pressure language, reasoning scaffolds, word caps or delegation mandates turned up. Every finding is a stale fact or a contradiction between files:

1. **Owned paths are stale in 11 domain agents.** Paths rooted at `src/main/kotlin/com/pafoid/skate/engine/...` no longer exist since the module split; the code lives in `engine-runtime/` (and `engine-desktop/`). Agents are told they own directories that don't exist. Each file's own "Paths without a root" rule already resolves unrooted paths across all three roots.
2. **Contradiction on the full test suite.** The integrator and lead files say never to run `build.sh full` (human, 2026-12-15). But `integrate.sh` runs it unless `SKIP_TESTS=1`, and the `integrate-round` skill still treats it as the gate before a PR.
3. **"Never merge other branches."** 18 domain agents carry this rule, yet the same files, both skills and the lead tell them to merge master or `integration/<round>`. Only android and vulkan carry the corrected wording.

Counts by group:
- **Group 1 (outdated prompt text):** 1 medium, 1 low.
- **Group 2 (skill and configuration files):** 5 high, 2 medium, 6 flagged conflicts, 2 low.
- **Group 3 (tool descriptions):** not applicable.
- **Group 4 (request config):** not applicable.

This audit did not run your code or prompts, so it has not measured what any change does on your project. Test each change before you rely on it.

## Findings

### High confidence

**H1. Owned paths that no longer exist** (Group 2, volatile specifics).
- **Repository evidence:** every rooted `src/main/kotlin/com/pafoid/skate/engine/<x>` path is missing. The same path exists under `engine-runtime/src/main/kotlin`, and `export/android` under `engine-desktop`. `src/main/kotlin/com/pafoid/skate/app` exists in none of the three roots.
- **Action:** rewrite to the unrooted form; remove the `app/**` line.

| Generated (line) | Source (line) | Text |
|---|---|---|
| `.claude/agents/skate-render.md:17` | `.github/agents/skate-render.agent.md:16` | `` `src/main/kotlin/com/pafoid/skate/engine/render/**` `` |
| `.claude/agents/skate-assets.md:17` | `.github/agents/skate-assets.agent.md:16` | `` `src/main/kotlin/com/pafoid/skate/engine/assets/**` `` |
| `.claude/agents/skate-audio.md:17` | `.github/agents/skate-audio.agent.md:16` | `` `src/main/kotlin/com/pafoid/skate/engine/audio/**` `` |
| `.claude/agents/skate-input.md:17` | `.github/agents/skate-input.agent.md:16` | `` `src/main/kotlin/com/pafoid/skate/engine/input/**` `` |
| `.claude/agents/skate-physics.md:17` | `.github/agents/skate-physics.agent.md:16` | `` `src/main/kotlin/com/pafoid/skate/engine/physics3d/**` `` |
| `.claude/agents/skate-ecs.md:17` | `.github/agents/skate-ecs.agent.md:16` | `src/main/kotlin/com/pafoid/skate/engine/ecs/** (core: ...)` |
| `.claude/agents/skate-gameui.md:17` | `.github/agents/skate-gameui.agent.md:16` | `new src/main/kotlin/com/pafoid/skate/engine/ui/**` |
| `.claude/agents/skate-scripting.md:18` | `.github/agents/skate-scripting.agent.md:17` | `new src/main/kotlin/com/pafoid/skate/engine/scripting/**` |
| `.claude/agents/skate-android.md:20-21` | `.github/agents/skate-android.agent.md:19-20` | `.../engine/render/rhi/gles/**`, `.../engine/export/android/**` |
| `.claude/agents/skate-vulkan.md:17` | `.github/agents/skate-vulkan.agent.md:16` | `` `src/main/kotlin/com/pafoid/skate/engine/render/rhi/vulkan/**` `` |
| `.claude/agents/skate-editor.md:18` | `.github/agents/skate-editor.agent.md:17` | `` `src/main/kotlin/com/pafoid/skate/app/**` `` |

**H2. Conditions on tasks that are already done** (Group 2, time-sensitive content).
- **Where:**
  - `skate-render.md:31` (source `.github/agents/skate-render.agent.md:30`): "Keep shared code in includes once REN-05 lands."
  - `skate-assets.md:27` (source `.github/agents/skate-assets.agent.md:26`): "never by raw path, once AST-02 lands."
- **Evidence:** both REN-05 and AST-02 are `[x]` in `docs/backlog-archive.md`.
- **Action:** rewrite.

**H3. `herdr-dispatch` misstates `herd.sh`'s defaults** (Group 2).
- **Where:** `.claude/skills/herdr-dispatch/SKILL.md:34` (source `.github/skills/herdr-dispatch/SKILL.md:34`): "a bare `herd.sh` also starts every missing agent with the defaults: `copilot`, no worktree, the main checkout".
- **Contradicted by:**
  - `tools/herdr/herd.sh:24-25` and `:114` (flags, then the running herd, then `herd.conf`; `copilot` only when no `herd.conf` exists);
  - `tools/herdr/herd.conf` (`kind=claude`, `worktrees=1`);
  - line 10 of the same skill.
- **Action:** rewrite.

**H4. The integrator's description contradicts its body** (Group 2, conflict).
- **Where:** `skate-integrator.md:3` (source `.github/agents/skate-integrator.agent.md:3`): "runs the full suite".
- **Contradicted by:** line 17 of the same file (2026-12-15): "Do not run `build.sh full`".
- **Action:** rewrite.

**H5. The integrator's step 1 leads to the full suite** (Group 2, conflict).
- **Where:** `skate-integrator.md:15` (source `.github/agents/skate-integrator.agent.md:14`): "(set `SKIP_TESTS=1` while resolving conflicts)".
- **Why:** `tools/herdr/integrate.sh:94-103` runs `build.sh full` unless `SKIP_TESTS=1`, and step 3 of the same file forbids that.
- **Action:** rewrite.

### Medium confidence

**M1. A rule phrased as a pending decision** (Group 2, history narrative).
- **Where:** `skate-online.md:25` (source `.github/agents/skate-online.agent.md:24`): "unless the lead approves otherwise in NET-01".
- **Evidence:** NET-01 is done (archive).
- **Action:** rewrite.

**M2. find-skills: one canned answer and install counts that go stale** (Group 1c example over-indexing; Group 2 volatile).
- **Where:** `~/.claude/skills/find-skills/SKILL.md:84-93` (a single gold "Example response") and `:48-49`, `:87` (hard-coded "100K+" and "185K installs").
- **Scope note:** affects all projects; it is a third-party skill, so an edit diverges from upstream.
- **Action:** rewrite.

**M3. task-observer core file is too long** (Group 2, verbose SKILL.md and history narratives).
- **Where:** `~/.claude/skills/task-observer/SKILL.md`: 45k chars, loaded every lead session.
- **Why:** much of its rationale repeats `references/`, and it carries anecdotes ("roughly forty of ninety-one", "Observed: an unattended run").
- **Scope note:** affects all projects.
- **Action:** rewrite. Covered by the slim copy already staged at `~/.claude/skill-updates/2026-12-16/task-observer/SKILL.md` (29k chars, validator passes); no separate hunk.

### Flagged: no edit proposed (prohibitions, gates or conflicts the user decides)

**F1. "Never merge other branches" vs being told to merge.**
- **Where:** 18 domain agents, herdr protocol step 3 (`.github/agents/skate-<d>.agent.md`, herdr protocol): "Never push, rebase or merge other branches."
- **Contradicted by:**
  - the exit-2 row in the same files ("merge master into your branch");
  - `integrate-round:28` (owner runs `git merge integration/<round>`);
  - `integrate-round:38` (`git merge master` on agent branches).
- **Suggested form:** the wording android and vulkan adopted on 2026-12-07: "Never push or rebase; merge only the branches the lead names in your prompt."

**F2. Rebase vs merge on conflicts.**
- **Where:** `skate-lead.md:78` (source `.github/agents/skate-lead.agent.md`, Loop step 4): "ask the owning agent to rebase its branch onto the feature branch".
- **Contradicted by:** `integrate-round:28` ("merge, not rebase", with the reason that agent branches carry merge commits and squash-merged history), `skate-integrator.md:16`, and the domain agents' "never rebase".
- **Why not edited:** blame can't order them, because line 78 was rewritten whole on 2026-12-15. The repository's reasoning favours merge.

**F3. Re-running a task's tests before `issues done`.**
- **Where:** `herdr-dispatch:54` (2026-12-05): DONE means "verify by running the task's tests ... then `issues done`".
- **Contradicted by:** `skate-lead.md:72` (human, 2026-12-13): "Do not rerun the task's tests yourself when the DONE line reports a green run".
- **Why not edited:** the newer rule wins by date, but the edit drops a check that gates `issues done`.
- **Suggested text:** "DONE: when the line reports a green test run, skim the diff and `issues done <ID>`; rerun the tests only when it names none or a failed one."

**F4. The full suite as the PR gate.**
- **Where:** `integrate-round:23` ("runs the full suite through the builder") and `:30` ("The full test run must show no failures"); source `.github/skills/integrate-round/SKILL.md`.
- **Contradicted by:** `skate-integrator.md:17` and `skate-lead.md:78` (human, 2026-12-15): GPU tests and architecture guards locally, sharded CI as the unit check.
- **Why not edited:** it changes a gate.
- **Suggested fix:** steps 1 and 4 use `SKIP_TESTS=1`, then `build.sh gpu`, the architecture guards and green CI. `integrate.sh`'s default could follow (a TLG change).

**F5. Which co-author trailer the integrator uses.**
- **Where:** `skate-integrator.md:26` (2026-11-29) always uses the Copilot `Co-authored-by` trailer.
- **Contradicted by:** `integrate-round:53` (2026-11-25): "the co-author trailer of the CLI that made them".
- **Why not edited:** blame favours the Copilot line, but `herd.conf` runs the herd as Claude. Pick one.

**F6. The AI-kit `CLAUDE.md` files load game-project rules into the engine repo.**
- **Where:** `docs/ai-kit/CLAUDE.md:1` and `src/main/resources/templates/ai/CLAUDE.md:1` (`@AGENTS.md`).
- **What loads:** "There is no Gradle build and no `src/` folder", "Change project data through operations", "Write what you learned in GAME.md". These reach any session that works under those folders.
- **Why not edited:** they are product files. The fix (shipping them under another name and renaming at generation) is an SMP/CLI design call.

### Low (flag only)

- **Task-ID archaeology** in the shared blocks: "(TLG-89)", "(TLG-104)", "(TLG-79)", "round 27 was 190 files", tooling's "since 2026-12-13". These also work as lookup handles, so no edit. "(human, <date>)" markers record who set a rule and are kept on purpose.
- **`templates/**`** in `skate-samples.md:17` resolves to `src/main/kotlin/com/pafoid/skate/templates` (exists). Its description ("scenes, scripts, strings") fits `src/main/resources/templates`; not checked.
- **Not a finding:** `skate-lead.md:9` "You do not implement domain tasks yourself" matches the orchestrator signal but reflects worktree ownership, not a delegation mandate.

## Proposed diff

Each hunk names the source to edit. Afterwards run `tools/herdr/sync-agents.sh` and commit `.github/` and `.claude/` together.

### H1: owned paths

```diff
--- .github/agents/skate-render.agent.md        (generated: .claude/agents/skate-render.md)
-- `src/main/kotlin/com/pafoid/skate/engine/render/**`
+- engine/render/**
--- .github/agents/skate-assets.agent.md        (generated: .claude/agents/skate-assets.md)
-- `src/main/kotlin/com/pafoid/skate/engine/assets/**`
+- engine/assets/**
--- .github/agents/skate-audio.agent.md         (generated: .claude/agents/skate-audio.md)
-- `src/main/kotlin/com/pafoid/skate/engine/audio/**`
+- engine/audio/**
--- .github/agents/skate-input.agent.md         (generated: .claude/agents/skate-input.md)
-- `src/main/kotlin/com/pafoid/skate/engine/input/**`
+- engine/input/**
--- .github/agents/skate-physics.agent.md       (generated: .claude/agents/skate-physics.md)
-- `src/main/kotlin/com/pafoid/skate/engine/physics3d/**`
+- engine/physics3d/**
--- .github/agents/skate-ecs.agent.md           (generated: .claude/agents/skate-ecs.md)
-- src/main/kotlin/com/pafoid/skate/engine/ecs/** (core: GameObject, Scene, SceneManager, SystemManager, GameObjectManager, TransformSystem, Component, System)
+- engine/ecs/** (core: GameObject, Scene, SceneManager, SystemManager, GameObjectManager, TransformSystem, Component, System)
--- .github/agents/skate-gameui.agent.md        (generated: .claude/agents/skate-gameui.md)
-- new src/main/kotlin/com/pafoid/skate/engine/ui/**
+- engine/ui/**
--- .github/agents/skate-scripting.agent.md     (generated: .claude/agents/skate-scripting.md)
-- new src/main/kotlin/com/pafoid/skate/engine/scripting/**
+- engine/scripting/**
--- .github/agents/skate-android.agent.md       (generated: .claude/agents/skate-android.md)
-- `src/main/kotlin/com/pafoid/skate/engine/render/rhi/gles/**` (GL ES backend, `GlesApi`, GLSL 330 to `320 es` translation)
-- `src/main/kotlin/com/pafoid/skate/engine/export/android/**` (APK assembly, signing, manifest patching; no editor UI)
+- engine/render/rhi/gles/** (GL ES backend, `GlesApi`, GLSL 330 to `320 es` translation)
+- engine/export/android/** (APK assembly, signing, manifest patching; no editor UI)
--- .github/agents/skate-vulkan.agent.md        (generated: .claude/agents/skate-vulkan.md)
-- `src/main/kotlin/com/pafoid/skate/engine/render/rhi/vulkan/**`
+- engine/render/rhi/vulkan/**
--- .github/agents/skate-editor.agent.md        (generated: .claude/agents/skate-editor.md)
 - `src/main/kotlin/com/pafoid/skate/editor/**`
-- `src/main/kotlin/com/pafoid/skate/app/**`
```

### H2: conditions on finished tasks

```diff
--- .github/agents/skate-render.agent.md        (generated: .claude/agents/skate-render.md)
-- Shaders live in `assets/Shaders/*.glsl`. Keep shared code in includes once REN-05 lands.
+- Shaders live in `assets/Shaders/*.glsl`. Keep shared code in includes.
--- .github/agents/skate-assets.agent.md        (generated: .claude/agents/skate-assets.md)
-- Reference assets by GUID, never by raw path, once AST-02 lands.
+- Reference assets by GUID, never by raw path.
```

### H3: herd.sh defaults

```diff
--- .github/skills/herdr-dispatch/SKILL.md      (mirrored: .claude/skills/herdr-dispatch/SKILL.md)
-- `BLOCKED <ID>: builder down`: restart the builder with `tools/herdr/builder.sh serve` in the `builder` tab (a bare `herd.sh` also starts every missing agent with the defaults: `copilot`, no worktree, the main checkout), check `tools/herdr/build.sh ping`, then tell the agent to rerun.
+- `BLOCKED <ID>: builder down`: restart the builder with `tools/herdr/herd.sh --builder-only` (or `tools/herdr/builder.sh serve` in the `builder` tab; a bare `herd.sh` also starts every missing agent, like the running herd, else as `tools/herdr/herd.conf` says), check `tools/herdr/build.sh ping`, then tell the agent to rerun.
```

(The rest of that bullet, from "`BLOCKED <ID>: build host failure`", is unchanged.)

### H4: integrator description

```diff
--- .github/agents/skate-integrator.agent.md    (generated: .claude/agents/skate-integrator.md)
-description: "Skate engine Integration agent (no task prefix): merges finished agents/<domain> branches into integration/<round>, resolves additive conflicts, runs the full suite, fixes integration-only failures through the owners, opens the PR and checks CI."
+description: "Skate engine Integration agent (no task prefix): merges finished agents/<domain> branches into integration/<round>, resolves additive conflicts, runs the GPU tests and architecture guards, fixes integration-only failures through the owners, opens the PR and checks CI."
```

### H5: integrator step 1

```diff
--- .github/agents/skate-integrator.agent.md    (generated: .claude/agents/skate-integrator.md)
-1. `git fetch`, then `BASE=master tools/herdr/integrate.sh <round> <domain>[=<sha>]...` (pinned commits as `<domain>=<sha>`; a stale copy of the script exits 2) (set `SKIP_TESTS=1` while resolving conflicts). Check first that each branch carries new work (`git merge-tree --write-tree master agents/<d>`).
+1. `git fetch`, then `SKIP_TESTS=1 BASE=master tools/herdr/integrate.sh <round> <domain>[=<sha>]...` (pinned commits as `<domain>=<sha>`; a stale copy of the script exits 2). Always set `SKIP_TESTS=1`: without it the script runs `build.sh full`, which step 3 rules out. Check first that each branch carries new work (`git merge-tree --write-tree master agents/<d>`).
```

### M1: NET-01

```diff
--- .github/agents/skate-online.agent.md        (generated: .claude/agents/skate-online.md)
-- Use a client-server model with server authority unless the lead approves otherwise in NET-01.
+- Use a client-server model with server authority (the NET-01 decision); a change needs the lead's approval.
```

### M2: find-skills (user scope, all projects)

```diff
--- ~/.claude/skills/find-skills/SKILL.md
-For example, top skills for web development include:
-- `vercel-labs/agent-skills` — React, Next.js, web design (100K+ installs each)
-- `anthropics/skills` — Frontend design, document processing (100K+ installs)
+Well-known sources include `vercel-labs/agent-skills` (React, Next.js, web design) and `anthropics/skills` (frontend design, document processing); read the current install counts on the leaderboard.
@@
-Example response:
-
-```
-I found a skill that might help! The "react-best-practices" skill provides
-React and Next.js performance optimization guidelines from Vercel Engineering.
-(185K installs)
-
-To install it:
-npx skills add vercel-labs/agent-skills@react-best-practices
-
-Learn more: https://skills.sh/vercel-labs/agent-skills/react-best-practices
-```
```

### M3: task-observer (user scope, all projects)

No hunk. Install the staged copy after review:

1. Check that `sha256sum ~/.claude/skills/task-observer/SKILL.md` still starts `1e8cd3d707fb035e`.
2. Run `cp ~/.claude/skill-updates/2026-12-16/task-observer/SKILL.md ~/.claude/skills/task-observer/SKILL.md`.
3. Bump `.claude-plugin/plugin.json` to 3.7.1 too, or keep both at 3.7.0.

## After applying

- Run `tools/herdr/sync-agents.sh`. `grep -rn 'src/main/kotlin/com/pafoid/skate/engine/' .claude/agents .github/agents` should print nothing.
- Settle F1–F6 by deciding which side of each pair wins, then re-read both lines.
