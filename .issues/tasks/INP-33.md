id: INP-33
title: Input action recorder (resolved project actions per frame and per second)
status: doing
priority: P2
assignee: skate-input
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (docs/audit/2026-12-16-testing-load.md §3 INP-a) record resolved actions from InputSystem in both InputTimeline forms.
- Done when: round-trip test record -> timeline -> playback gives the same action stream.
