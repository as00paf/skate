id: AST-91
title: ProjectRuntime.reset forgets ProjectSurfaces source, current and stamps
status: doing
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (AND-32 NEEDS AST) after a packed game, ProjectSurfaces.source still holds the pack's AssetsResolver, which kept a whole engine reachable on Android. Add ProjectSurfaces.reset() called from ProjectRuntime.reset(); then skate-android drops its PackCaches workaround (ProjectSurfaces.sync(AssetPaths())).
- Done when: a test shows ProjectRuntime.reset() leaves no reference to the previous resolver; NEEDS AND to drop the workaround.
