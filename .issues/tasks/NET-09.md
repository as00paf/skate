id: NET-09
title: Network components inspector
status: doing
priority: P2
assignee: skate-online
deps: ECS-29
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (QA-20 gap, docs/design/QA-20.md) `NetworkIdentity`, `NetState.values` and `LoopbackPredictionComponent` have no keys and are mostly runtime state: `@Transient` or read-only.
- Done when: every listed field is shown, editable with the right widget and range, tooltipped and translated (EN+FR); its entries leave `src/test/resources/architecture/component-inspector-allowlist.txt`; tests.
