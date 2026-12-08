id: GPL-61
title: Traversal states for the new Mixamo clips (ANI-51)
status: doing
priority: P2
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-07
updated: 2026-12-08
---
- Do: (NEEDS from ANI-51) add traversal states that play the shipped clips: STEP_UP (request step_up, clip parkour_step_up), WALL_CLIMB (parkour_wall_up / parkour_wall_down), LADDER (parkour_ladder), a running wall climb (parkour_wall_run_climb), DROP (parkour_ledge_drop); play parkour_shimmy_left when shimmying left; drive moves from the clip's root movement so the authored warp windows apply. Merge agents/animation.
- Done when: each state has a transition test and plays its clip; the showcase parkour row (or the TLG-41 course) has a step, a climbable wall and a ladder; gameplay tests green.
