# SMP-6: AI kit prose: the AGENTS.md hub and five skills (CLI-5 slice SMP-a)

What changed: the AI files that New Project writes (with "AI files" ticked) now hold real guidance instead of
stubs:

- `AGENTS.md` (the hub): layout, seven rules (change project data through operations, inspect first, never guess an
  operation, `.meta` files, input through actions, text through string keys, check your work), "How to work" with
  the `skate` commands and how to check a change.
- `.github/copilot-instructions.md`: points Copilot at the hub and the skills.
- Five skills, each with concepts, a workflow, a worked example and common mistakes: `skate-project`,
  `skate-scenes`, `skate-scripting`, `skate-operations`, `skate-physics`. The other five are SMP-7.

The kit as a project gets it is in `docs/ai-kit/` (`_claude` is `.claude`), so you can read it on GitHub without
creating a project.

## Steps

1. Read `docs/ai-kit/_AGENTS.md` (the project's `AGENTS.md`, SMP-13). Expected: under 120 lines; the skill and agent tables at the end; "How to work"
   says to run `scene.run` and `logs.list` in one `skate batch`, and that a headless run does not play scripts or
   physics yet.
2. Read `docs/ai-kit/_claude/skills/skate-scenes/SKILL.md` and `skate-physics/SKILL.md`. Expected: each has a
   "Worked example" section whose commands use operations listed in its `references/operations.md`.
3. Optional, with a built CLI (`gradlew.bat :tools:cli:installDist`): create a project with
   `skate create KitTest --template empty --ai-files`, save the `level.jsonl` lines of the `skate-scenes` worked
   example into `KitTest/level.jsonl`, then run `skate batch KitTest KitTest/level.jsonl` and
   `skate op scene.entities KitTest --scene MainScene`. Expected: the batch succeeds and `Level/Ramp` has
   `BoxCollider3D` and `RigidBody3D`. Same with the `skate-physics` `ball.jsonl` and `skate-operations` `crate.jsonl` lines.
4. Optional: give a fresh AI agent only the `KitTest` folder and ask it for a small game. This is the QA kit
   eval of CLI-5; note where it gets stuck.

## Covered headless

- `AiKitSyncTest` (CLI-7): every operation id and `ctx.` member the prose names exists; skill frontmatter and
  sizes (200 lines, hub 120); golden copy `docs/ai-kit/` current.
- `AiKitProseTest` (new): every `{"op": ...}` batch line of the five worked examples runs, in order, on a new
  empty project, and the ramp, ball and crate end up with their collider and body. Each of the five skills has a "Worked example" that runs at least one real operation and
  a "Common mistakes" section; the hub has its rules, "How to work", validate, `logs.list`, batch and `GAME.md`, and
  names the five skills; the Copilot file points at the hub and the skills.

Not run by the agent: step 3 (needs the installed CLI on Windows) and step 4.
