id: REN-82
title: Android 3r: render runtime off org.lwjgl.system (NativeMemory)
status: doing
priority: P2
assignee: skate-render
deps: ECS-49
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) migrate render runtime files from org.lwjgl.system to NativeMemory.
- Done when: no render runtime file imports org.lwjgl.system; render and GPU tests green.
