id: SCR-18
title: Script facade for ScatterItem.detach()
status: doing
priority: P3
assignee: skate-scripting
deps: REN-68
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (TLG-20 gap F, docs/design/TLG-20.md) scripts can detach a scatter item from its terrain (ScatterItem.detach()) before moving or taking it; Kotlin, Lua and TypeScript.
- Done when: a script API test detaches a scatter item and it is recorded the same as a gameplay detach; scripting tests green.
