id: REN-70
title: ScatterItem follow-ups from the ECS-37 review
status: doing
priority: P2
assignee: skate-render
deps: REN-68
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (ECS-37 review of REN-68, points 1, 2, 4) (4, bug) loading a save after moving an item on a loaded chunk: the unload's move record must not overwrite a loaded DESTROYED record; (2) ScatterItem.of uses addComponent; (1) detach() keeps the terrain's full transform or documents the rotation-0 rule where detach is called.
- Done when: a test loads a save that destroys a moved item and it stays destroyed; render and ECS tests green.
