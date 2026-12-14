id: SCR-24
title: Scripts read Health (ScriptHealth facade) and restart the scene
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (TLG-59 NEEDS SCR) a read-only ScriptHealth facade (current, max, dead) registered as "Health", and scene.restart() reloading the scene as the pause menu does; on every script host.
- Done when: script API tests read Health on an entity and restart a scene; docs list both.
