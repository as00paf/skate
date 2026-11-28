id: PHY-36
title: Collider and RigidBody inspector keys and layer widget
status: doing
priority: P1
assignee: skate-physics
deps: 
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (QA-20 gap, docs/design/QA-20.md) `CapsuleCollider3D`, `CylinderCollider3D` and `RigidBody3D` show `!!component.X.f!!` (no label or tooltip keys); `collisionLayer`/`collisionMask` need a layer-name bitmask widget, not a raw int; size fields need ranges.
- Done when: every listed field is shown, editable with the right widget and range, tooltipped and translated (EN+FR); its entries leave `src/test/resources/architecture/component-inspector-allowlist.txt`; tests.
