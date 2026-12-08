id: AUD-25
title: Android 4u: AudioDevice seam (AL and EFX calls used)
status: todo
priority: P2
assignee: 
deps: ECS-49
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) add AudioDevice covering the AL/EFX calls the engine uses, with the LWJGL OpenAL implementation behind it; desktop identical.
- Done when: audio runs through AudioDevice; tests with a fake device; audio tests green.
