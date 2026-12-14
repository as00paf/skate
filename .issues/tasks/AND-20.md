id: AND-20
title: Showcase holds 30 fps on GL ES 3.2 hardware with the mobile tier
status: doing
priority: P3
assignee: skate-android
deps: REN-96
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (AND-17 follow-up; lead decision 2026-12-14: the 30 fps target applies to GL ES 3.2 hardware, not the emulator's GL ES 3.0 translator) profile the Showcase on a device and tune MobileQualityTier and systems cost (physics fixed steps, animation) to 30 fps.
- Done when: build.sh android device on GL ES 3.2 hardware records >=30 fps for the Showcase.
- Lead 2026-12-14: Pixel 2 XL (Android 11, API 30) tried, can't install (minSdk 36). Waiting for the human's newer phone over wireless adb (USB port broken).
- Lead 2026-12-14: Pixel 8 Pro connected over USB (serial 37301FDJG004HB, API 37); REN-96 is done. Pixel 5 (API 34) dropped by the human.
- Lead 2026-12-14: Pixel 8 Pro now on Wi-Fi adb, serial 10.0.0.249:34159 (paired).
