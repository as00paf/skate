id: AND-3
title: AND-2: Android player app
status: todo
priority: P2
assignee: 
deps: AND-1, AND-2, AST-72, AST-73
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) Activity + EGL 3.2 thread, AndroidPlatformHost (pause, resume, context loss, safe area, back to the pause menu), pack from the APK asset, saves in filesDir, NoOpPlatformServices.
- Done when: an instrumented test on the emulator loads the Showcase pack, renders, pauses and resumes keeping the scene.
