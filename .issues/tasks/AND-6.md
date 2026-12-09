id: AND-6
title: AND-5: OpenAL Soft (NDK, AAudio) behind AudioDevice
status: todo
priority: P2
assignee: 
deps: AND-3, AUD-25
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) build OpenAL Soft with the NDK (AAudio backend) and a JNI binding for the AudioDevice calls, EFX included (AUD reviews).
- Done when: instrumented test plays a 3D source with reverb on the emulator; desktop audio unchanged.
