id: TLG-98
title: builder: one restart marks running jobs infra_failed 'restarted mid-run twice'
status: doing
priority: P3
assignee: skate-tooling
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: on 2026-12-15 11:56 a single builder restart (Ctrl-C, then serve) turned the three running jobs into infra_failed with 'the builder restarted mid-run twice' instead of re-queuing them once (builder.py ~587). Fix the count, or re-queue left-over running jobs on the first recovery.
- Done when: builder_test.py covers one restart re-queuing a running job, and two restarts failing it.
