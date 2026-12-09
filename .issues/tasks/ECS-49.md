id: ECS-49
title: Android 3: NativeMemory facade over direct ByteBuffers
status: done
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) add the NativeMemory facade replacing org.lwjgl.system memory helpers for runtime code (REN, AST, AUD migrate their files in follow-ups).
- Done when: facade with tests; one runtime caller migrated as the example; tests green.
