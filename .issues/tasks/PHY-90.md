id: PHY-90
title: A cloth component without a garment draws nothing
status: todo
priority: P3
assignee: 
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: from SMP-55: a ClothComponent on its own simulates but no mesh is drawn, so the showcase flag had to be an item worn by its pole. Draw a mesh for a plain flag or banner made of a ClothComponent only (skate-render for the draw side if needed).
- Done when: adding a Cloth component to an empty object in the editor shows a cloth that moves in Play, with a test.
