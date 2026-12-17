id: AND-26
title: Android player shows the project splash (BUG-033)
status: doing
priority: P2
assignee: skate-android
deps: 
note: 
created: 2026-12-15
updated: 2026-12-16
---
- Do: (TLG-103 NEEDS AND) in android/.../game/EngineGame.kt, after openPacked(...) succeeds and before host.run(GameLoop(...)), call GameStartup.runWithSplash(project, engine.renderer::showSplash) { host.run(...) } (or engine.renderer.showSplash(project.splashPath, project.splashSeconds)).
- Done when: a test shows the splash call before the loop; emulator screenshot shows the splash.
