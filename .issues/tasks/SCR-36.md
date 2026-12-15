id: SCR-36
title: Wire ProjectScripts into ProjectModuleHost
status: doing
priority: P1
assignee: skate-scripting
deps: SCR-32, SCR-31
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (SCR-32 NEEDS SCR, agents/ecs 54ea9aeab) ProjectModuleHost loads ProjectScripts.discover(Code/) at project open after the module's register, install(engine)/uninstall() around Play, refresh() from the Code/ watcher; both share HookLedger.process.
- Done when: a test opens a project with a module and a Lua project script, plays, edits the script and sees its registrations replaced.
- CLI-14 NEEDS SCR: project scripts need a status and error API so code.status can report their state and scene.run can fail on them (CLI then wires it).
