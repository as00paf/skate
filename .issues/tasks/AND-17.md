id: AND-17
title: Wire the mobile quality tier on Android and tune it to 30 fps
status: doing
priority: P2
assignee: skate-android
deps: REN-83
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (REN-83 NEEDS AND) apply MobileQualityTier on Android before the renderer creates its scene frame buffer (MSAA is read at creation), mapping ShadowQualityLevel/msaaSamples/lodErrorScale/lodBias from the project; tune the tier's fields until the Showcase holds 30 fps on the emulator.
- Done when: Showcase at >=30 fps on the emulator with the tier on; device test records fps.
