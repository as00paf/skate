id: REN-51
title: TerrainComponent inspector
status: doing
priority: P2
assignee: skate-render
deps: ECS-29
note: 
created: 2026-11-28
updated: 2026-12-06
---
- Do: (QA-20 gap, docs/design/QA-20.md) recipe, stamps, layers, biomes, climate, biomeSource, asset (and scatter rules, noise settings) have no inspector fields or keys; every value editable with list add/remove/reorder.
- Done when: every listed field is shown, editable with the right widget and range, tooltipped and translated (EN+FR); its entries leave `src/test/resources/architecture/component-inspector-allowlist.txt`; tests.
