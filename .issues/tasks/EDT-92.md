id: EDT-92
title: Terrain inspector and tools (REN-28 task 10)
status: doing
priority: P2
assignee: skate-vulkan
deps: ECS-17, AST-36
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (NEEDS from REN-36): terrain inspector (presets via `TerrainComponent.applyPreset`), sculpt and paint brushes writing `TerrainChunkData.setHeight` then `runtime.markEdited()`, a stamp gizmo, "Flatten terrain under", all undoable.
- Done when: A terrain can be sculpted, painted and stamped from the editor with undo; tests.
- Also (REN-36 tasks 5–7): inspectors for biomes, layer rules, scatter rules, layers and climate; a toggle for `TerrainDebug.showBiomes`; biome paint writing `paintedBiomeIds` with `biomeSource = PAINTED`, then `runtime.markEdited()` (sculpting calls it too and now recomputes splat and scatter). (AST-36): create a terrain asset from the inspector with `TerrainAssetStore.create(<project>/Assets/Data, name, terrain)` and call `TerrainAssets.save(terrain)` on scene save and after sculpt strokes.
- Also (REN-42): when the editor creates a TerrainComponent, write `seedName = "terrain/<entity name>"` (Add Component path or this inspector) so renaming the entity keeps its ground (`key()` no longer does it); show a note when `spacingCapped()` is true.
- Design (`docs/design/EDT-92.md`, approved 2026-11-17): tools picked in the inspector only; the first stroke auto-creates the terrain asset; brushes Raise, Lower, Smooth, Flatten and Paint biome (Noise and Ramp in EDT-97); stamps edited with viewport handles plus fields; "Flatten terrain under" in the object context menu; the biome, layer-rule, scatter-rule and climate inspectors are split out to EDT-96.
