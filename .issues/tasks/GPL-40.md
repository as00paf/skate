id: GPL-40
title: REWRITE Player and skater control in the standard ECS way (design first)
status: doing
priority: P0
assignee: skate-gameplay
deps: EDT-107, EDT-108
note: 
created: 2026-11-28
updated: 2026-12-05
---
- Do: (human, 2026-11-25): player/skater control is not ECS-standard today (PlayerController holds config, behavior, ground state and foot IK; PlayerMotionSystem drives it). Write `docs/design/GPL-40.md`: split into small data components and systems (input state, motion/intent, ground and character state, skate state, foot IK, camera follow); systems read and write components, no behaviour object with hidden state, everything serialized and shown in the inspector. InputStateComponent is part of the refactor (who writes it, who reads it, how the project input actions of INP-11 feed it). Include migration of saved scenes and prefabs and the MainScene and Feature Showcase impact. Folds in GPL-34 and ANI-34. Needs human approval before code.
- Done when: The design `docs/design/GPL-40.md` is approved (slice GPL-40a done in round 41d; human, 2026-11-25, see its §11: one InputSampleSystem writes InputStateComponent from INP-11 actions; no migration, MainScene, Skater prefab and Showcase updated by hand; foot IK off by default until the walk is verified); the rewrite then lands in the slices of its §9 with tests, the Skater is fully editable in the inspector, and walking, riding and tricks behave as before.
- Slice GPL-40b done in round 42b (InputSampleSystem is the sole writer of InputStateComponent; CharacterInputSampler deleted). Next: GPL-40c.
- Round 43a: slice GPL-40c dispatched to skate-gameplay.
- Slice GPL-40c done in round 43a (LocomotionComponent/LocomotionSystem/CharacterMotionSystem/MotionIntent; PlayerController and Locomotion inspectors, closes GPL-34). Human test of slices a-c next, then d.
- Slice GPL-40d done in round 44 (MountRiderComponent, MountSystem, RespawnSystem). Next: GPL-40e after human test.
- Round 45b (own PR): slice GPL-40e dispatched to skate-gameplay 2026-11-28; NET review of SkaterPredictionModel changes.
- Slice GPL-40e done in round 45b (SkateBehavior replaced by SkateState/SkateCombo/SkateTrickInput components and SkateIntentSystem/SkateStateSystem; NET review OK). Human test of 45b next.
- Round 46b (own PR): slice GPL-40f dispatched to skate-gameplay 2026-11-29; ANI review.
- Slice GPL-40f done in round 46b (CharacterAnimationComponent/System; ANI review fixed). Next: GPL-40g = ANI-34 (foot IK), then h.
- Round 48e: slice GPL-40h dispatched to skate-gameplay 2026-12-05 (GPL-40g = ANI-34 done).
