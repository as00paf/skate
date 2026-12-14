id: TLG-78
title: Builder: report and refuse a server older than master's builder.py
status: doing
priority: P3
assignee: skate-tooling
deps: 
note: 
created: 2026-12-13
updated: 2026-12-14
---
- Do: the server records the sha256 of builder.py at start in state.json; build.sh warns (or the request carries the client's hash and the server refuses) when they differ; document 'restart with builder.sh serve' as the fix.
- Done when: builder_test covers a hash mismatch; an env field the server does not apply is never silently dropped.
