id: REN-71
title: SurfaceTypes reads project .sksurface assets (AST-57)
status: doing
priority: P3
assignee: skate-render
deps: 
note: 
created: 2026-12-07
updated: 2026-12-08
---
- Do: (NEEDS from AST-57) in engine/terrain/surface/SurfaceType.kt make SurfaceTypes.find(id)/get(id) check ProjectSurfaces.find(id) (engine.assets.surface) before the built-ins, and ALL = built-ins with project overrides swapped in plus the project's new ids (ProjectSurfaces.current); caches watch ProjectSurfaces.version. Merge agents/assets.
- Done when: a test shows a project .sksurface overriding a built-in and adding a new id; render tests green.
