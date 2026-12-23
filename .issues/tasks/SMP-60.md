id: SMP-60
title: Feature Showcase: floor label at each area's near edge
status: doing
priority: P3
assignee: skate-samples
deps: REN-143
note: 
created: 2026-12-22
updated: 2026-12-23
---
- Do: docs/design/SMP-showcase-layout.md, Signage: one floor label per area (same string key showcase.area.<key>) with the world text component of GUI-60.
- Done when: 29 areas are labelled in EN and FR, tests green.
- Slice 6 of docs/design/GUI-60.md (agents/gameui 6b1d69468; approved by the lead 2026-12-22 with all four recommendations: plain text allowed beside the key, unlit, CAMERA turns about world Y, outline included): also a World text demo in the Rendering zone, and new short keys showcase.sign.<key> instead of showcase.area.<key> (those are whole sentences).
