id: INP-14
title: InputStateComponent read-only while playing
status: done
priority: P3
assignee: 
deps: 
note: 
created: 2026-11-28
updated: 2026-11-29
---
- Do: (EDT-106 audit, `docs/design/EDT-106.md`; UI written by the owner, reviewed by skate-editor): remove it from Add Component and show it read-only (live values) while playing (EDT-106 Q2).
- Done when: It is not addable and shows live values in Play; test.
- Decision (human, 2026-11-18): code-only components are hidden from Add Component and shown read-only with live values (also ECS-24).
