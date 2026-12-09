id: AST-70
title: Android 3a: asset loaders off org.lwjgl.system (NativeMemory)
status: doing
priority: P2
assignee: skate-assets
deps: ECS-49
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) migrate asset loader runtime files to NativeMemory.
- Done when: no asset runtime file imports org.lwjgl.system; asset tests green.
