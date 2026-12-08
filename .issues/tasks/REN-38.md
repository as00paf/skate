id: REN-38
title: World phase E: vegetation (`docs/design/REN-28.md` §12, `docs/design/REN-29.md` §12)
status: doing
priority: P3
assignee: skate-render
deps: AST-65
note: 
created: 2026-11-28
updated: 2026-12-08
---
- Do: REN-29 tasks 4, 5, 6, 18 (PHY: edit-mode physics queries), 17 (foliage on meshes), 10b (EDT), 11, 13b (TLG), 14b (VK).
- Done when: Grass, trees and bushes on flat areas, terrain and meshes, streamed with the terrain; tests per task.
- 38a, 38b done 2026-12-08 (c9045c792, 542a3da6c). Lead: start 38c now, assuming edit-mode colliders already answer raycasts (prove it in a test; NEEDS PHY if not). 38d waits for AST-65 (bake hook). Follow-ups: ECS-43, TLG-48, EDT-158, AST-65, PHY-57, VK-15 (parked).
- AST-65 done 2026-12-08 (6330ccf2a); its NEEDS REN go into 38c/38d: (1) VegetationRenderer loadType via FoliageAssets.get(it, assetsManager.paths), rebuild on FoliageAssets.version(ref); (2) shader_3d_default.glsl multiplies albedo by fColor (line 177): use white tint under WIND+TREE so bark doesn't render black; (3) 38d sets FoliageImpostors.baker; (4) FoliagePlacer reads masks with FoliageMasks.read(paths, FoliageMasks.maskPath(scenePath, entityGuid, layer)).
- 38c done 2026-12-08 (foliage on static meshes; edit-mode raycasts proven, no PHY work).
