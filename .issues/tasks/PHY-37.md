id: PHY-37
title: MeshCollider, CustomCollider and CompoundHull inspector
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-11-28
updated: 2026-11-29
---
- Do: (QA-20 gap, docs/design/QA-20.md) `MeshCollider3D` (baked vertices/indices, `meshRef` asset picker, offset), `CustomCollider3D.hullPoints`, `CompoundHullCollider3D.hulls`: show baked counts read-only plus a mesh-source picker and rebake.
- Done when: every listed field is shown, editable with the right widget and range, tooltipped and translated (EN+FR); its entries leave `src/test/resources/architecture/component-inspector-allowlist.txt`; tests.
