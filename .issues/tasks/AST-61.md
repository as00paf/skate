id: AST-61
title: PHY-29b: .skfracture asset type
status: doing
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from PHY-29 29b, docs/design/PHY-29.md) add the .skfracture type (FractureData.EXTENSION) to the asset registry, packing and hot reload, loaded with FractureFormat.decode; merge agents/physics.
- Done when: a .skfracture loads, packs and hot-reloads in tests; asset tests green.
