id: TLG-55
title: Android 2: Gradle split :engine-runtime / :engine-desktop / :editor
status: todo
priority: P2
assignee: 
deps: ECS-48
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) split the build; guard that :engine-runtime has no LWJGL, AWT, ImageIO, ImGui, Graal or Steam imports; desktop game jar and editor unchanged (lead reviews the build change).
- Done when: the three modules build, the guard passes, the desktop game jar and editor run as before; full suite green.
