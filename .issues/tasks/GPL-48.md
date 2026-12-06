id: GPL-48
title: CQ: TrickEvent into GameplayEvent, SpotCameraSystem to engine, GameMain TODO
status: doing
priority: P1
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: (code-quality round 49, human Discord 2026-12-05; GameEngine.md rules 13-14) replace TrickEvent (engine/events/TrickEvents.kt) with GameplayEvent and delete it; move game/camera/SpotCameraSystem.kt into the engine; resolve the GameMain.testDraw TODO; convert the clear companion-object cases in game/**.
- Done when: TrickEvent gone; SpotCameraSystem in engine; no TODO in game/**; MainScene still plays; tests green.
