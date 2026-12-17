id: SMP-15
title: AI kit skate-game-ui: options-menu recipe (volume, language, quit) and Continue with ctx.saves.data
status: doing
priority: P2
assignee: skate-samples
deps: SCR-40
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (SCR-40 NEEDS GUI, QA-53 G6) skate-game-ui SKILL.md (kit templates and docs/ai-kit copies) gets an options-menu recipe using ctx.game.masterVolume, ctx.game.setLanguage and ctx.game.quit, plus ctx.saves.data with the saves.loaded event for Continue. Dispatch after SCR-40 is on master.
- Done when: kit files updated; AiKitSyncTest and AiKitProseTest green.
