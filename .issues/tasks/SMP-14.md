id: SMP-14
title: AI kit text fixes from the eval: vehicle example, player recipe, report length, one-session-per-scene, dry-run advice
status: doing
priority: P2
assignee: skate-samples
deps: 
note: 
created: 2026-12-16
updated: 2026-12-17
---
- Do: (QA-53 G9, G10, G13, G14, docs/audit/CLI-5-kit-eval.md (agents/qa 972aba721 until merged; bugs in docs/bugs.md)) worked vehicle example in skate-physics, player-character recipe, sub-agent report limit enforced or relaxed, rule that one session edits a scene at a time, drop 'dry-run saves nothing' until BUG-034 is fixed.
- Done when: kit files updated; AiKitSyncTest green.
- Also (PHY-71 NEEDS SMP): the worked vehicle example shows maxPitchRollAngle; the player-character recipe uses CharacterBody3D (no angular damping or upright script).
