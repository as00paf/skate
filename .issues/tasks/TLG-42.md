id: TLG-42
title: Feature Showcase City area from the bundled MACBA OSM tile
status: doing
priority: P3
assignee: skate-tooling
deps: AST-53
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from AST-53, agents/assets) a Feature Showcase 'City' area that calls CityGenerator(projectDir, serializer).generateSample(OsmSamples.BARCELONA_MACBA, project.physicsBackend) when the template is created, places PrefabService.instantiate(result.prefab) in the area, and shows CityGenerator.ATTRIBUTION on a label beside it.
- Done when: the showcase smoke test finds the city prefab and the attribution label; docs/testing entry.
