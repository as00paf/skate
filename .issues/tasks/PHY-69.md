id: PHY-69
title: Cleanup: PHY dead and test-only code from the QA-50 report
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: the PHY rows of docs/audit/cleanup-report.md and docs/audit/cleanup-candidates.tsv (QA-50; agents/qa at 39cea81e8 until merged). Keep every feature (owner goal): delete only dead or test-only code; wire, don't delete, unfinished features named in the report. Fix your unused imports too (detekt UnusedImports, no baseline).
- Done when: each PHY row is deleted or kept with a reason in the DONE line; domain and architecture tests green.
