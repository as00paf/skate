id: AND-38
title: Verify the new Tetris (SMP-40) on the Android device
status: doing
priority: P1
assignee: skate-android
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: merge agents/samples dfafb9209 (SMP-40: start menu, saved best score, touch pad, new look); build and run the Tetris sample on the Pixel 8 Pro through the device lane; check the menu, touch controls, best score surviving a restart, and frame rate (log device state: idle, not charging, thermal). Fix Android-side problems; report sample-side ones as NEEDS SMP.
- Done when: Tetris runs on the device with menu, touch and saved score working, screenshots and fps in docs/testing/SMP-40.md or the result.
