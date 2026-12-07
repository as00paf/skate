id: AST-32
title: Measure the pack index; protobuf only if it pays (AST-18)
status: doing
priority: P3
assignee: skate-assets
deps: AST-18, AST-27
note: 
created: 2026-11-28
updated: 2026-12-06
---
- Do: Per `docs/design/AST-18.md` rev 2: measure the JSON atlas cost at game start-up; convert it to proto3 through `kotlinx-serialization-protobuf` only if it exceeds 5 %; otherwise keep JSON and add random-access pack reads. Editable files stay JSON; the network format is unchanged; no inspect command.
- Done when: The measurement is recorded in the note, and the chosen path is implemented with tests.
