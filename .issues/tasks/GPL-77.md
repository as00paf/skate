id: GPL-77
title: GPL-74c: perception and brain
status: todo
priority: P2
assignee: 
deps: GPL-76, AST-74
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (GPL-74 slice, docs/design/GPL-74.md §8, approved 2026-12-08 (lead Q1 own grid, Q2 editor bake + .nav, Q3 character controller via AI input; human Q4 tinted humanoid + new clips, Q5 ragdoll then gone after 5 s)) AI component, .aiprofile tuning, AiStep (all §4.2 states), sight with staggering, NoiseEvent (CombatSystem, run/land), factions, ally alert, CombatSystem.fire, aim with spread through aimPitch/aimYaw, AI debug drawing; death = ragdoll then removed after 5 s.
- Done when: AiStep transition tests per §4.2 row; sight (cone, range, occluded) and hearing tests; headless fight where a shooter kills a dummy player and a rusher reaches the player round a cover box; a killed enemy ragdolls and is removed after 5 s.
