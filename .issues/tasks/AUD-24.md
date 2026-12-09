id: AUD-24
title: Android 3u: audio streaming off org.lwjgl.system (NativeMemory)
status: doing
priority: P2
assignee: skate-audio
deps: ECS-49
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) migrate audio streaming runtime files to NativeMemory.
- Done when: no audio runtime file imports org.lwjgl.system; audio tests green.
