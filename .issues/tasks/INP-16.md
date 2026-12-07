id: INP-16
title: InputStateComponent runtime fields
status: doing
priority: P2
assignee: skate-input
deps: GPL-40
note: 
created: 2026-11-28
updated: 2026-12-06
---
- Do: (QA-20 gap, docs/design/QA-20.md) the 7 serialized per-frame fields have no keys. Covered by GPL-40b (InputStateComponent rework): decide there between `@Transient` and a read-only debug section.
- Done when: Resolved with GPL-40b; its allowlist entries removed.
