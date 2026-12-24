id: AND-44
title: Attach the saved settings before the first scene loads in the Android player
status: doing
priority: P3
assignee: skate-android
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: from GUI-69 (agents/gameui f6fe6810b, same fix in GameMain.kt): EngineGame.kt attaches the saved settings after openPacked, so first-scene scripts may read defaults. Attach them before openPacked too and keep the later attach.
- Done when: a script in the first scene reads the player's saved settings on Android.
