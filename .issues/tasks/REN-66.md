id: REN-66
title: TerrainComponent.rerollButton bound by TerrainSystem to reroll()
status: doing
priority: P2
assignee: skate-render
deps: REN-60
note: 
created: 2026-12-06
updated: 2026-12-06
---
- Do: (NEEDS from TLG-18) add a rerollButton: String field to TerrainComponent, bound by TerrainSystem to reroll() the way EnvironmentSystem binds fogCycleButton.
- Done when: a unit test shows pressing the bound button rerolls the terrain seed; terrain tests green.
