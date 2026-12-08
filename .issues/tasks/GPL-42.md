id: GPL-42
title: Health, inventory and equipment inspector
status: doing
priority: P2
assignee: skate-gameplay
deps: ECS-29, GPL-45
note: 
created: 2026-11-28
updated: 2026-12-08
---
- Do: (QA-20 gap, docs/design/QA-20.md) `HealthComponent.resistances`, `InventoryComponent.slots`, `EquipmentComponent.equipped` are not drawn: map and list editors with item pickers.
- Done when: every listed field is shown, editable with the right widget and range, tooltipped and translated (EN+FR); its entries leave `src/test/resources/architecture/component-inspector-allowlist.txt`; tests.
