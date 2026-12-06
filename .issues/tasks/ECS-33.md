id: ECS-33
title: Bind-pose SkeletonComponent on scene open for animated skinned objects
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-06
updated: 2026-12-06
---
- Do: (NEEDS from skate-gameplay, GPL-37) generated scenes now keep path-only models, so in SceneManager.resolveAssets, after the RenderComponent resolve, add SkeletonComponent(SkeletonPose(model.skeleton)) to objects with an Animator and a skinned model but no SkeletonComponent; stub loadModel on the relaxed AssetsManager mock in ProjectManagerCreateTest.EveryTemplateCreatesAndReopens. Patch in the GPL-37 report (skate-gameplay, branch agents/gameplay 9de495dba).
- Done when: a unit test proves an opened scene's Animator+skinned object gets a bind-pose skeleton and one with an existing SkeletonComponent is untouched; ProjectManagerCreateTest and ECS tests green.
