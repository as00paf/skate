id: SMP-73
title: Showcase settings screen: add and remove a key for an action
status: doing
priority: P3
assignee: skate-scripting
deps: SMP-61, INP-42
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: from INP-42 (agents/input 8497e88e1): ctx.controls has add and remove since then. The Showcase settings screen of SMP-61 (agents/gameui 19ebc9960) already rebinds one key; let it also add a second key and remove it. Same screen as SCR-81: do them together.
- Done when: the screen adds, removes and resets a key by mouse, keyboard and gamepad, and the change is there after a restart.
