id: TLG-43
title: FeatureShowcaseSmokeTest: city colliders are in the physics world (PHY-49)
status: doing
priority: P3
assignee: skate-tooling
deps: PHY-49
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from PHY-49) update the FeatureShowcaseSmokeTest comment that says the city's colliders are not in the physics world, and assert that a raycast hits the city once the scene plays.
- Done when: the smoke test asserts the city is solid; sample tests green.
