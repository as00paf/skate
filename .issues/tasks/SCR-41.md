id: SCR-41
title: ctx.scene.restart() docs: exported game restores the current scene's own snapshot
status: doing
priority: P2
assignee: skate-scripting
deps: TLG-136
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (TLG-136 NEEDS SCR) update the ctx.scene.restart() wording in docs/scripting-api.md:13 and ScriptApi.kt:159 to 'an exported game restores the current scene as it was when it became current'; regenerate script-api.md if generated.
- Done when: both texts updated; script API doc sync test green.
