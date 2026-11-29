id: GUI-23
title: UIMap and UIMapMarker inspector keys
status: done
priority: P2
assignee: skate-gameui
deps: ECS-29
note: 
created: 2026-11-28
updated: 2026-11-29
---
- Do: (QA-20 gap, docs/design/QA-20.md) `UIMapComponent` and `UIMapMarkerComponent` have no `ui.inspector.*` label/tooltip keys; the UI inspector skips final fields and has no GameObject/asset picker or Float range.
- Done when: every listed field is shown, editable with the right widget and range, tooltipped and translated (EN+FR); its entries leave `src/test/resources/architecture/component-inspector-allowlist.txt`; tests.
- Round 45a (PR group: round-44 follow-ups) dispatched 2026-11-28.
