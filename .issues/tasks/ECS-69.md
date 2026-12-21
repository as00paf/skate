id: ECS-69
title: Transform rotation stored as a quaternion: design note
status: done
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/audit/engine-norms.md (agents/qa 55071c2f9) §9.1 (human 2026-12-21: store a quaternion): design note docs/design/<ID>.md: Transform stores a quaternion, inspector shows and edits Euler degrees, scene files may keep degrees (ECS-09), list every PHY/ANI/GPL/EDT reader that converts to Euler today and the migration slices with owners.
- Done when: design approved by the lead, slices filed.
- Result: approved 2026-12-21 (keep both rotation and orientation). Slices: ECS-77 ECS-78 PHY-82 ANI-71 GPL-110 EDT-273 SCR-65 NET-38 REN-129 QA-82
