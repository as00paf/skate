id: ANI-77
title: Pole climb and pole slide with IK instead of clips
status: doing
priority: P3
assignee: skate-animation
deps: ANI-74
note: 
created: 2026-12-21
updated: 2026-12-30
---
- Do: when the human provides Pole Climb and Pole Slide clips (human 2026-12-21: skipped until found), import and map them, remove both from TraversalComponent.UNCLIPPED.
- Done when: both pole moves play a clip in the Parkour template.
- Human, 2026-12-30: the clips cannot be found; use IK instead. This replaces the Do and Done when above. Do: pole climb starts from the ladder climb clip already in the engine, or another clip we have, with hands and feet placed on the pole by IK: hands grip it one above the other, in step with the distance climbed (still while he holds, backward going down), feet and knees clamp it from both sides. Pole slide is one held pose: both hands around the pole, legs wrapped, a small sway and look down. No new downloaded clip. Done when: both pole moves have their pose in the Parkour template and in the Walker of the Feature Showcase, if he climbs poles; a test in the real scene keeps hands within 5 cm of the pole's surface and out of it, knees and elbows bend the right way, no jump in or out of the move; UNCLIPPED no longer lists them; pictures from the side and front for the human.
