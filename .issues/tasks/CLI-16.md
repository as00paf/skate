id: CLI-16
title: code.status uses ProjectModuleHost.status(); scene.run fails on project-script load errors
status: doing
priority: P1
assignee: skate-cli
deps: SCR-37
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (SCR-37 NEEDS CLI, agents/scripting dfd73e931) code.status reports ProjectModuleHost.status() (module errors, run errors, failed systems, scripts with state, errors and registrations) instead of listing Code/ files; scene.run fails on ProjectModuleHost.loadErrors too.
- Done when: CLI and MCP tests show a failing Lua project script in code.status and failing scene.run.
