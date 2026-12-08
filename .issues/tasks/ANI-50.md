id: ANI-50
title: Review GPL-54 stairs foot IK and GPL-49 walking/sink; decide foot IK on stairs and foot sink on sand/snow
status: doing
priority: P2
assignee: skate-animation
deps: GPL-54
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (owner review of GPL-54 on agents/gameplay) review FootIk.kt, FootIkSystem.kt and FootIkComponent.kt changes; decide (ANI owns it) whether foot IK stays on at walking speed on stairs so the lookahead and pelvis limit apply while walking, and implement that choice.
- Done when: the review and the decision are in the task result; any fixes committed with tests; animation tests green.
- Also (GPL-49): review the walking speed scale in LocomotionStep.targetSpeed and the hover sink on MountRiderComponent; decide whether walking feet sink on sand and snow.
