id: GPL-76
title: GPL-74b: Nav Agent
status: todo
priority: P2
assignee: 
deps: GPL-75, INP-25
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (GPL-74 slice, docs/design/GPL-74.md §8, approved 2026-12-08 (lead Q1 own grid, Q2 editor bake + .nav, Q3 character controller via AI input; human Q4 tinted humanoid + new clips, Q5 ragdoll then gone after 5 s)) Nav Agent component and system: path following, re-planning, velocity-obstacle avoidance, CHARACTER mode through the AI input, KINEMATIC mode; AiDebugDraw for grid and paths via DebugRenderer.
- Done when: tests: reaches a goal round a wall; two agents cross head-on and in a doorway without touching; headless Bullet test where a walker follows a path up a ramp.
