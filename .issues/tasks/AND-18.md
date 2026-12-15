id: AND-18
title: android-smoke: showcaseApk works without ~/.android/debug.keystore
status: done
priority: P1
assignee: skate-android
deps: REN-98
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (60b-25 integrator NEEDS AND) create the debug keystore with keytool when it is missing (build task), or generate it in android-smoke.yml before the build; run 49326107698 failed on it.
- Done when: android-smoke.yml passes on a clean runner (gh workflow run android-smoke.yml), which also closes QA-47.
- Lead 2026-12-14: master run 49352873746 got past the build (keystore and CLI natives fixed) but the emulator did not boot within 10 minutes (exit 124).
- Lead 2026-12-14: master run 49445546568 (REN-98 merged): 7/9 pass; ShowcasePlayerTest times out waiting for frames (0 frames) and ExportedApkTest fails, on the SwiftShader emulator.
- Human 2026-12-14: if the two showcase tests pass on the real device, drop them from the emulator smoke set instead of fixing SwiftShader.
