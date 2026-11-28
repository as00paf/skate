id: TLG-19
title: CLI export uses `builds/` instead of `Builds/`
status: todo
priority: P3
assignee: 
deps: 
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (NEEDS from AST-39): `tools/cli/.../SkateCliService.kt:124` (pack) creates and checks `File(projectDir, "builds")` while `AssetsPacker` writes to `ProjectLayout.BUILDS_DIR` (`Builds/`); on a case-sensitive folder the CLI fails with "Packing did not produce …". Use `AssetsPacker.defaultOutputDir(project)`.
- Done when: `skate export` works on a case-sensitive folder; test.
