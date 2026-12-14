id: REN-83
title: Android export (TLG-12 slice 17): mobile quality tier
status: doing
priority: P2
assignee: skate-render
deps: AND-3
note: 
created: 2026-12-08
updated: 2026-12-14
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) define a Mobile tier (one shadow cascade, no SSAO, half-res bloom, no MSAA on HDR, lower terrain LOD); AND tunes it on device until the Showcase holds 30 fps on the emulator.
- Done when: the tier exists with tests; AND reports 30 fps on the emulator.
