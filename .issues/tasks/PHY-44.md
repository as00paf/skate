id: PHY-44
title: Apply model import collision setting when placing a model
status: doing
priority: P2
assignee: skate-physics
deps: AST-46
note: 
created: 2026-11-29
updated: 2026-11-29
---
- Do: when a 3D model is placed in a scene, read 3dModel.importSettings.collision from its sidecar and give it a collider accordingly (via Physics3DFactory abstractions).
- Done when: placing a model whose import settings request a collider yields a GameObject with that collider; unit test covers none/convex/mesh.
