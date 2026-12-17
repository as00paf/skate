id: INP-35
title: Input timeline advances by simulated time, not the first Play frame's real dt
status: doing
priority: P2
assignee: skate-input
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (GPL-99 NEEDS INP) InputSystem.update steps the input timeline with the frame's real-time dt, so the first Play frame (~5.3 s after a project load) applies the press at 1.0 s and the release at 1.2 s together and docs/testing/EDT-206-jump.jsonl never jumps in the editor. Advance by simulated time (capped like SystemManager maxFixedSteps x fixedTimeStep), or start the clock at the first Play frame.
- Done when: a test with a long first frame keeps press and release on separate frames; build.sh run editor --play --input docs/testing/EDT-206-jump.jsonl shows the jump.
