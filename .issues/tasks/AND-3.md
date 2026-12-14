id: AND-3
title: Android player app
status: doing
priority: P2
assignee: skate-android
deps: AND-1, AND-2, AST-72, AST-73
note: 
created: 2026-12-08
updated: 2026-12-13
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) Activity + EGL 3.2 thread, AndroidPlatformHost (pause, resume, context loss, safe area, back to the pause menu), pack from the APK asset, saves in filesDir, NoOpPlatformServices.
- Done when: an instrumented test on the emulator loads the Showcase pack, renders, pauses and resumes keeping the scene.
- Note (AND-10): AND-10's remaining check moves here: the emulator renders the showcase test scene on a GL ES 3.0 context through the player app.
- Note: the remaining check waits on TLG-61 (engine runtime building for Android).
