id: AND-43
title: Phone: check and measure the per-pixel shadow depth, and world text CPU on a release build
status: blocked
priority: P2
assignee: skate-android
deps: AND-42
note: waiting on the human: phone unlocked, screen staying on, silent, unplugged, unused for 30 to 40 min; test code on agents/android a42b09a29
created: 2026-12-23
updated: 2026-12-24
---
- Do: from AND-42: shadow casters now write depth per pixel on GL ES without EXT_depth_clamp, which turns off early depth tests. On the Pixel 8 Pro (idle, unplugged, no audio): check by eye that a large floor is lit, measure the shadow pass before and after in one session, rerun CloudCostDeviceTest after its move to PassCostBench, and measure world text CPU on a release build (0.29 to 0.32 ms on a debuggable one, budget 0.2 ms).
- Done when: the figures are in docs/testing with the device named; if the shadow pass costs more than 0.5 ms extra or world text is over budget on a release build, a fix or a task with the cause.
- TLG-180: the device runs of 2026-12-23 (20261223-182238-android-8712, 20261223-185400-android-8377) passed with every test skipped, so WorldTextCostDeviceTest and ShadowCostDeviceTest have no figures from them: run both here.
