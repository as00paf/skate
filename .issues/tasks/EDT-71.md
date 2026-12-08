id: EDT-71
title: Map widget and city dialog (AST-17 slice b)
status: doing
priority: P2
assignee: skate-editor
deps: AST-34
note: 
created: 2026-11-28
updated: 2026-12-07
---
- Do: Per `docs/design/AST-17.md` rev 3 §8: generic ImGui map widget (`MapView`, `WebMercator`, `AreaSelection`), the city dialog with link/coords/search and the embedded map, feature overlay.
- Done when: An area can be picked on the map and generated; widget maths tested.
- API (from AST-34, 2026-11-17): build the dialog on `OsmMapServices` (tiles, attribution, `overpass()`), `OsmLink`, `GeoBox` (square/clamped) and `CityBuilder.stats()`, then call `CityGenerator.generate/regenerate/outdatedCities`. Also: an undoable command adding `PrefabService.instantiate(result.prefab)` to the scene, the Simple-backend note, the `CityGenerator.ATTRIBUTION` line, and Editor Settings fields for `osmTileUrl`/`osmTileAttribution`/`overpassUrl` plus "Clear map cache" (`clearCache()`).
