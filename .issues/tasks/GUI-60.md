id: GUI-60
title: Text in the 3D world: a component that draws a string key at an object's Transform
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: from SMP-50 (agents/samples e4cded823): the engine draws text on screen canvases only, so the Feature Showcase cannot label its areas on the floor. A component that draws a string-table key (or plain text) at the object's Transform: follows the language switch, can lie flat on the floor or stand up, optionally faces the camera, size in metres, colour, alignment, depth-tested, on GL, GL ES and Vulkan. Short design note first (docs/design/<ID>.md): reuse of the UI font atlas and batcher, where it sits in the render graph, what render and vulkan must do. Editor inspector, CLI/MCP parity (rule 15) and a Showcase demo are part of the plan.
- Done when: the design is approved and its slices are done; the component is in the Feature Showcase.
- Approved 2026-12-22, all four recommendations taken. This task is slice 1 (component, registry, UiFonts, WorldTextLayout, WorldTextSystem, WorldTextList); the others are their own tasks.
- Done when (slice 1): the unit tests of the design's slice 1 are green and the UI's look is unchanged.
