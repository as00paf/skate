id: SMP-58
title: Replay P: Feature Showcase Replay station
status: doing
priority: P3
assignee: skate-samples
deps: GUI-59
note: 
created: 2026-12-21
updated: 2026-12-25
---
- Do: docs/design/REN-130.md (agents/render fce74b6a8; approved 2026-12-21: state ring buffer, own minimal LGPL FFmpeg as a separate program using OS encoders, opt-in Build Settings option on in Skate, Videos/<Game>/, no .skreplay in the first cut, 1080p30 HUD hidden with audio) slice REN-130p: Showcase Replay station and docs/samples.md.
- Done when: station in the Showcase, scenario test green
- Also (TLG-156 NEEDS SMP): turn on includeVideoExport in the Skate template project.
- From SCR-67: the station also needs a script button that calls ctx.replay.export with progress and cancel (rules 9 and 12); no default scene shows ctx.replay yet.
- Before you start: reword docs/testing/EDT-287.md steps 1-2, which assume the Showcase has no skill tree (SMP-62 adds one).
