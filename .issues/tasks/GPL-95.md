id: GPL-95
title: Cleanup: GPL dead code and unmapped gameplay rows
status: doing
priority: P2
assignee: skate-gameplay
deps: TLG-90
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: the GPL rows of docs/audit/cleanup-report.md and docs/audit/cleanup-candidates.tsv (QA-50; agents/qa at 39cea81e8 until merged) plus the unmapped gameplay/traversal, items, camera and engine/gameplay rows, after the TLG-90 package move. Keep every feature (owner goal): delete only dead or test-only code; wire, don't delete, unfinished features named in the report. Fix your unused imports too (detekt UnusedImports, no baseline).
- Done when: each row is deleted or kept with a reason; game and architecture tests green.
