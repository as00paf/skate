id: SCR-39
title: ctx.scene.load works in the exported game for every scene (BUG-039)
status: doing
priority: P1
assignee: skate-scripting
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (QA-53 G7, docs/audit/CLI-5-kit-eval.md (agents/qa 972aba721 until merged; bugs in docs/bugs.md)) scene switching works headless but not in the export for any scene but the start scene (verify first; the export may pack only the start scene: NEEDS AST/TLG if so). Headless runs open every scene, which hid it.
- Done when: an exported game switches scenes from a script (test on the packed game); headless runs load scenes the way the export does (CLI follow-up if needed).
