id: CLI-24
title: Dry-run and failed batches must not save (BUG-034)
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (QA-53 G1, docs/audit/CLI-5-kit-eval.md (agents/qa 972aba721 until merged; bugs in docs/bugs.md)) EditorSession.close -> ProjectManager.closeProject saves every changed scene, so --dry-run and a batch that fails partway persist their edits; all 7 eval runs duplicated a level or HUD this way. Close without saving unless the batch committed.
- Done when: tests show a dry-run batch and a failing batch leave scene files byte-identical; a committed batch saves.
