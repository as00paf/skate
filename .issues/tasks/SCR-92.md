id: SCR-92
title: Scripts can tell that a destructible prop broke
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: found in SMP-89. A broken prop with remains stays in the scene as a hidden entity, so range.kts reads visible == false; a prop hidden for another reason would look broken. Give scripts a clear way: a broken field on a facade and a hook or event when it breaks (who and where, if the engine knows), in every script language. Check what the engine already publishes first. Then use it in range.kts and drop the visible check.
- Done when: tests in Kotlin, Lua and TypeScript see a prop break once; range.kts uses it and its tests pass; docs/scripting-api.md and the AI kit describe it.
