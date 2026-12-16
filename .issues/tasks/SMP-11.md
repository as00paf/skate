id: SMP-11
title: Cleanup: SMP dead code rows
status: doing
priority: P2
assignee: skate-samples
deps: TLG-90
note: 
created: 2026-12-15
updated: 2026-12-16
---
- Do: the SMP rows of docs/audit/cleanup-report.md and docs/audit/cleanup-candidates.tsv (QA-50; agents/qa at 39cea81e8 until merged), after the TLG-90 package move. Keep every feature (owner goal): delete only dead or test-only code; wire, don't delete, unfinished features named in the report. Fix your unused imports too (detekt UnusedImports, no baseline).
- Done when: each row is deleted or kept with a reason; templates tests green.
