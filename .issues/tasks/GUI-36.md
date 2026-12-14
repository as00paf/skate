id: GUI-36
title: ActionPlaceholders regex: escape the closing brace (Android's regex engine rejects it)
status: done
priority: P1
assignee: skate-gameui
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (AND-3 NEEDS GUI) engine/ui ActionPlaceholders.kt:58's regex has an unescaped closing brace; Android's java.util.regex rejects it and the engine crashes starting its UI systems. Escape it (patch from skate-android: /tmp/claude-1000/-mnt-c-workspace-kotlin-skate-worktrees-android/d54cc7d6-cc89-4ab2-9c15-2225aaad06c4/scratchpad/gui-action-placeholders.patch).
- Done when: the pattern compiles on Android (AND-3's Showcase emulator test passes) and desktop placeholder tests still pass; a unit test pins the pattern.
