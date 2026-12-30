id: SMP-78
title: Templates build scenes with addChild, and the disk scene fixture prepares scenes as the engine does
status: doing
priority: P3
assignee: skate-ecs
deps: 
note: 
created: 2026-12-29
updated: 2026-12-30
---
- Do: (observations 0098, 0230) BigIsland, MarbleRun, Parkour, Racing and Tetris templates call scene.children.add (60 times), which leaves parent unset: AI targets and world positions are then wrong in headless tests. Use scene.addChild. DiskSceneRig (DefaultScenesFixture.kt) returns a scene without linked parents and initialised components: prepare it like SceneManager.prepareScene.
- Done when: no template calls scene.children.add; a nested object read by DiskSceneRig has its real world position; the generated scenes do not change.
