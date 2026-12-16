id: AND-29
title: docs/android.md: mobile shadows and REN-109 fps row; confirmation ShowcasePlayerTest
status: doing
priority: P2
assignee: skate-android
deps: AND-27
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (REN-109 NEEDS AND) docs/android.md says mobile shadows use 6 local layers; now sun shadows only over 30 m (MobileQualityTier.MOBILE_SHADOWS). Add the REN-109 row to the frame-rate record (22.4 -> 34.3 fps). Run ShowcasePlayerTest once on the Pixel 8 Pro with render's 4fed59bea merged, using AND-27's preconditions.
- Done when: the doc is updated; one valid confirmation run (thermal 0, power-save off, app in front) is recorded.
- AND-27: docs/android.md also still gives the short serial 37301FDJG004HB; the device lane needs --serial adb-37301FDJG004HB-yUxjQt._adb-tls-connect._tcp. AND-27's valid runs (30.4, 28.6 fps) were without REN-109's shadow cut (4fed59bea).
