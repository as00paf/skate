id: TLG-12
title: Android export feasibility spike
status: done
priority: P3
assignee: skate-tooling
deps: 
note: 
created: 2026-11-28
updated: 2026-12-07
---
- Do: Write `docs/design/TLG-12.md`: LWJGL has no official Android support. Compare options (OpenGL ES backend vs. the Vulkan backend, launcher/packaging, input, assets), estimate cost and risk, and recommend go/no-go.
- Done when: The human approves the note.
- Human decisions 2026-12-07: (Q1) no phone preview / prototype gate; goal = export an APK that runs a showcase scene; GL ES backend, Android window, input and audio are all needed; Play Store integration nice-to-have, last. A new specialised agent for Android is wanted. (Q2) GL ES 3.2 only. (Q3) Kotlin scripts precompiled at export + Lua; no TypeScript. (Q4) Android SDK should already be installed (Android Studio); NDK may be missing; skate-builder gets a dedicated Android lane. (Q5) lead default: gamepad first, touch for UI only.
- Approved rev 2 by the human 2026-12-07, on hold: file the 19 slices (docs/design/TLG-12.md §6) once the current backlog is done. skate-android agent created 2026-12-07 (prefix AND). Human installs NDK, CMake, cmdline-tools and platform 36 in Android Studio.
