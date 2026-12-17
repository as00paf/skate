id: ANI-65
title: IkSetupSystem searches the whole scene by name every frame for IK targets outside the character
status: doing
priority: P3
assignee: skate-animation
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (ANI-64 follow-up) cache the resolved IK target references (invalidate on scene structure change or rename) instead of a per-frame by-name scene search; foot IK cost (~1.0 ms/frame on the Pixel 8 Pro) is otherwise mostly ground raycasts.
- Done when: a test shows no per-frame scene search with a cached target and correct re-resolve after rename/removal; animation tests green.
