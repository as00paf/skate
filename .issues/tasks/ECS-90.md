id: ECS-90
title: Remove the unused object layer (GameObject.layer, component query layerMask)
status: doing
priority: P2
assignee: skate-ecs
deps: ECS-87
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: EDT-292's finding, approved by the lead: nothing but one engine test uses it. Remove GameObject.layer, layerBit, LAYER_COUNT, ALL_LAYERS_MASK, the layerMask of component queries and the layer copy of ECS-89. Old scene files that hold a layer still load (unknown key ignored). Physics collision layers and terrain layers stay.
- Done when: no reference is left; an old scene with a layer loads; guards green.
