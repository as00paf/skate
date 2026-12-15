id: SMP-2
title: Showcase [AI] enemies use the humanoid controller
status: doing
priority: P2
assignee: skate-samples
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (GPL-85 NEEDS SMP) set the Feature Showcase [AI] enemies' Animator controllerPath = HUMANOID_CONTROLLER (engine:Animations/humanoid.controller.json); check the guard aims and recoils and the Rusher punches (docs/testing/GPL-85.md). Merge agents/gameplay first.
- Done when: the showcase test asserts the enemies' controller path; FeatureShowcaseAiTest still passes.
