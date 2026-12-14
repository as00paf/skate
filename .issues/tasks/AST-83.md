id: AST-83
title: Export label: lbl.export.target.android reads Android; translate the missing skate-player.aab failure
status: doing
priority: P3
assignee: skate-assets
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (EDT-190 NEEDS AST) in assets.properties rename lbl.export.target.android to "Android" (it builds an APK or an App Bundle); add an ExportDetail translation for a missing skate-player.aab.
- Done when: the label and the new detail exist in every locale file and the translation-coverage test passes.
