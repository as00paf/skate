id: PHY-43
title: Scene RagdollComponent builds its ragdoll bones on initialise
status: done
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-11-28
updated: 2026-11-29
---
- Do: (follow-up from skate-tooling, round 44, TLG-24) build the ragdoll bones when a RagdollComponent placed in a scene initialises, not only when created from code, so the showcase ragdoll works from the saved scene.
- Done when: a saved scene with a RagdollComponent ragdolls in Play after reload; test.
- Round 45a (PR group: round-44 follow-ups) dispatched 2026-11-28.
