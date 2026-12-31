id: AND-43
title: Phone: check and measure the per-pixel shadow depth, and world text CPU on a release build
status: doing
priority: P2
assignee: skate-android
deps: AND-42
note: 
created: 2026-12-23
updated: 2026-12-30
---
- Do: from AND-42: shadow casters now write depth per pixel on GL ES without EXT_depth_clamp, which turns off early depth tests. On the Pixel 8 Pro (idle, unplugged, no audio): check by eye that a large floor is lit, measure the shadow pass before and after in one session, rerun CloudCostDeviceTest after its move to PassCostBench, and measure world text CPU on a release build (0.29 to 0.32 ms on a debuggable one, budget 0.2 ms).
- Done when: the figures are in docs/testing with the device named; if the shadow pass costs more than 0.5 ms extra or world text is over budget on a release build, a fix or a task with the cause.
- TLG-180: the device runs of 2026-12-23 (20261223-182238-android-8712, 20261223-185400-android-8377) passed with every test skipped, so WorldTextCostDeviceTest and ShadowCostDeviceTest have no figures from them: run both here.
- 2026-12-30: the human connected a phone for AND-43 and AND-46; skate-android prepares, the runs start when the lead says the phone is authorized, on wireless adb and unplugged.
- 2026-12-30: rehearsal on the emulator first; the human uses the phone until about 19:55 and says when it is free: no phone run before that.
