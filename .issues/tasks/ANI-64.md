id: ANI-64
title: Mobile CPU: AnimationSystem 3.6 ms + foot IK 1.0 ms per frame in the Showcase on the Pixel 8 Pro
status: doing
priority: P2
assignee: skate-animation
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (REN-110 NEEDS ANI; docs/testing/REN-110.md) profile Animation.update and global bone transforms; cut redundant work (e.g. off-screen or distant skeletons, cached global transforms). A/B in one device session.
- Done when: AnimationSystem CPU per frame drops in a same-session A/B; animation tests green.
