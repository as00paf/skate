id: CLI-5
title: Project AI kit: design note (split skate-project into focused skills, generated and kept in sync)
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (phase 61 step 2, docs/plans/phase-61.md) design note docs/design/CLI-5.md for the AI files New Project generates (src/main/resources/templates/ai: AGENTS.md, SKILL.md, copilot-instructions.md): split into focused skills (layout and assets, scenes and prefabs, scripting API, CLI and MCP operations, physics and vehicles, game UI, animation, audio, multiplayer and export, testing a game headless) and decide whether some should be user-side agents; which files each AI tool reads (Claude, Copilot, Codex/AGENTS.md, others); generate the operation and script API sections from the engine's registries with a sync test; how existing projects get updates. Survey existing skill collections first with the find-skills skill and cite what you reuse. Template files are owned by SMP: slice the work per owner. Questions for the human in the note.
- Done when: the note is approved by the lead (and the human for its questions) and its slices are filed.
