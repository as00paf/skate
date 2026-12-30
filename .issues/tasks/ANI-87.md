id: ANI-87
title: The six Quaternius parkour clips play folded or upside down
status: doing
priority: P1
assignee: skate-animation
deps: SMP-84
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: assets/Animations/Parkour/Parkour*.skanim (climb up 1 m, jump start, in air, land, roll, idle) play folded or upside down on the default character; see the front row of docs/testing/SMP-84/animation.jpg. The Mixamo clips next to them are right. Find whether the import, the retargeting or the stored clips are wrong, fix the cause and convert the clips again if needed. Look for other users of these clips (the Parkour template).
- Done when: a shot of the Feature Showcase's Animation area shows the six characters upright in the right pose, and a test fails on the present clips (for example the head above the hips in idle).
