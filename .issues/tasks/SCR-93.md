id: SCR-93
title: Scripts can read what the character is doing
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: SMP-94 plan, section 5. Scripts in every language can read the traversal state, posture (standing, crouching, crawling, sliding, balancing), swim state and grounded or not, get an event when it changes, and learn why a move was refused (too high, too far, angle, no headroom, too slow). Check first what gameplay events and facades already give. The refusal reason comes from the traversal code: a small edit there is allowed.
- Done when: tests in Kotlin, Lua and TypeScript; docs/scripting-api.md and the AI kit describe it; SMP-94's HUD can show the reason.
