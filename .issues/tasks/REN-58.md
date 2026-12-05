id: REN-58
title: Standard screen-space selection and hover outline (replaces REN-57 hull outline)
status: doing
priority: P1
assignee: skate-render
deps: 
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: (human 2026-12-05, PR #98 screenshot): the REN-57 per-mesh hull outline draws an outline around every sub-mesh (skateboard wheels, trucks) and looks wrong. Do it the standard way: render the selected hierarchy into a mask, then a fixed-pixel-width edge/dilate (or jump-flood) outline of the combined silhouette. Selected: orange, solid; occluded parts faint. Hovered (human choice): thinner, semi-transparent outline in the same colour family. No tint and no per-mesh hull. Keep the existing colour/width editor settings and add hover ones. Nothing in play mode. Collider gizmos stay as they are. Base on integration/48c-1.
- Done when: Selecting the skateboard in MainScene shows one clean silhouette outline of constant pixel width at any distance; hover shows a thin faint outline; hull pass removed; GPU test of the mask and outline.
