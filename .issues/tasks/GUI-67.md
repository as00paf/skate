id: GUI-67
title: Map widget: turns with the player and shows which way the player faces
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from SMP-68: UIMapComponent draws -Z at the top, so in the FPS arena the player starts facing down the map. Add a heading-up option (the map turns with the followed object) and an arrow for the player that shows the facing direction in both modes.
- Done when: a layout test shows the marker and the map turned for a given heading; the FPS arena minimap uses it; existing maps are unchanged.
