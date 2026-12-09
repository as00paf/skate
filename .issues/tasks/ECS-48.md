id: ECS-48
title: Android 1: runtime code imports no editor package
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) move Project, GraphicsQuality, ScenePlaySnapshot, FileType and what GameMain needs from ProjectManager into engine or game; add a guard test (EDT reviews, QA guard).
- Done when: the guard test proves no runtime class imports com.pafoid.skate.editor; desktop game and editor unchanged; tests green.
