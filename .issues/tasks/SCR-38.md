id: SCR-38
title: Project scripts: Lua getComponent reaches UiText; ctx.scene.destroy works in project-script systems
status: doing
priority: P1
assignee: skate-scripting
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (SMP-9 NEEDS SCR) add the UiText case to the Lua host's getComponent (and check the TS host for the same gap); give ProjectScriptSystem's ScriptSceneImpl a destroyer so ctx.scene.destroy removes the object.
- Done when: tests show a Lua script setting a UiText label and a project-script system destroying an object (returns true, object gone).
