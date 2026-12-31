id: ECS-98
title: A scene left with ctx.scene.load keeps its old state
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: found in SMP-69. After a play only the start scene is restored: a scene entered with ctx.scene.load keeps its changed state into later scenarios of the same run, and probably after Stop in the editor (not checked: check it first; an edited scene that is saved after Stop would then lose data). Restore every scene that a play touched. Also there is no way to enter a visited scene fresh: decide from what engines usually do (loading a scene gives it as saved unless asked otherwise) and check who relies on the kept state (FPS arena's range, CrashBang!, templates, saves) before changing the default; list them in the result.
- Done when: tests show that every visited scene is as before after Stop and between scenarios, and that a script can enter a scene fresh; docs for scripts say what a load does.
- Lead 2026-12-30: a plain ctx.scene.load always gives the scene as saved, as an exported game already does; no keep-state parameter (nobody uses it and an export cannot honour it).
