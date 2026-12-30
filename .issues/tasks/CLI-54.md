id: CLI-54
title: EDT-264 slice CLI-b: small Command contract
status: doing
priority: P3
assignee: skate-cli
deps: EDT-270
note: 
created: 2026-12-21
updated: 2026-12-30
---
- Do: docs/design/EDT-consolidation.md §4.2 slice CLI-b (human 2026-12-21: last, after EDT-d): drop CommandCategory and the marker interfaces for OpKind, one failure channel, one name. Mechanical bulk edit over ~127 command files; the lead warns the area owners first.
- Done when: one contract, all command tests green.
