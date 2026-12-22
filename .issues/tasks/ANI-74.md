id: ANI-74
title: Parkour clips for the new GPL-104 moves
status: doing
priority: P1
assignee: skate-animation
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: from GPL-104 (agents/gameplay): clips for crouch idle/walk, slide, crawl, balance, pole climb and pole slide, monkey bars, and side wall run (left and right), from Mixamo or retargeted, In Place where the move drives the body. Map them in the locomotion and traversal default animations and remove them from TraversalComponent.UNCLIPPED (a small GPL-side edit is fine, it is about animation). If a clip must be downloaded by the human, list exactly which in the status line.
- Done when: each of those moves plays a clip in the Parkour template; UNCLIPPED empty for them.
- Human 2026-12-21: use 'Run And Swing' for monkey bars; skip pole climb/slide until the human finds clips (ANI-77).
