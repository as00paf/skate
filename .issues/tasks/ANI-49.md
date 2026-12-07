id: ANI-49
title: Exported games can read .skanim clips (ANI-32 regression)
status: doing
priority: P1
assignee: skate-assets
deps: 
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from GPL-53) ExportedGameModelsTest fails on ShowcaseIkWeights.skanim added by ANI-32: the exported game can't read that clip. Make the export pack and load .skanim clips (coordinate with AST if ProjectExporter needs a change; report NEEDS AST).
- Done when: ExportedGameModelsTest passes with the showcase .skanim clip; animation and asset tests green.
- Lead 2026-12-07: assigned to skate-assets (export/packing owner) while skate-animation is on the parkour slices; ANI reviews any change in animation code.
