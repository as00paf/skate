id: AND-36
title: Android honours the project's FIXED aspect (letterbox bars)
status: doing
priority: P2
assignee: skate-android
deps: TLG-141
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (REN-121) EngineGame passes project.display to GameLoop and overrides Target.present(window, view): bar-colour clear, then blit into the view, as desktop GameMain does (TLG-141 on agents/tooling).
- Done when: an Android test shows the letterbox rect and bar clear for a FIXED 16:9 project.
- Also (TLG-144): docs/android.md 'Device scenario runs (AND-30)': replace the 'is the builder's part (TLG)' sentence with the usage line for build.sh android device --scenario <file>.
