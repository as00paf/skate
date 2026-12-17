id: TLG-87
title: Engine/game separation: implement the approved TLG-85 slices
status: done
priority: P1
assignee: 
deps: TLG-85, QA-52, GPL-91, GPL-92, SMP-4, TLG-90, SMP-5, TLG-91, GPL-93, TLG-92, TLG-93
note: 
created: 2026-12-14
updated: 2026-12-16
---
- Do: (phase 61, docs/plans/phase-61.md) carry out docs/design/TLG-85.md once approved: the lead splits this into per-owner slices and closes this task when they are done.
- Done when: the boundary guard test passes and every TLG-85 slice is done.
- Result: S0 QA-52, S1 GPL-91, S2 GPL-92 (+SMP-4), S3 TLG-90, S4 SMP-5, S5 TLG-91, S6 GPL-93, S7 TLG-92, S8 TLG-93 (its slices SCR-28/29/30/31/32, AST-86, CLI-14, EDT-197); all done, boundary guard green on master.
