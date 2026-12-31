id: AND-47
title: Pause menu Restart restores the launch scene after a scene switch
status: doing
priority: P1
assignee: skate-android
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: found by reading the code in ECS-98. On Android the pause menu's Restart (EngineGame.installGameUi) always restores the launch scene, even after a script has switched scenes. Restart the current scene, as desktop's GameSceneRestart does; share its code if possible.
- Done when: a test switches scene and restarts the current one; checked on a phone or emulator when one is available, otherwise said.
