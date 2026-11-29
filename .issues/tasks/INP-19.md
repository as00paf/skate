id: INP-19
title: InputSystem subscribes to ApplyMappings once, not per scene load
status: done
priority: P2
assignee: skate-input
deps: 
note: 
created: 2026-11-29
updated: 2026-11-29
---
- Do: (NEEDS from skate-scripting, SCR-12) InputSystem subscribes to EngineAction.ApplyMappings inside init(scene): the event is missed before the first scene loads and the listener is added again on every scene load. Nothing publishes it any more; remove it or subscribe once in the constructor.
- Done when: no duplicate listeners after several scene loads; mappings apply with no scene loaded; test.
- Round 46a dispatched 2026-11-29.
