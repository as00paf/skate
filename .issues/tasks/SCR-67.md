id: SCR-67
title: Replay M: replay script API
status: doing
priority: P3
assignee: skate-scripting
deps: GUI-59
note: 
created: 2026-12-21
updated: 2026-12-22
---
- Do: docs/design/REN-130.md (agents/render fce74b6a8; approved 2026-12-21: state ring buffer, own minimal LGPL FFmpeg as a separate program using OS encoders, opt-in Build Settings option on in Skate, Videos/<Game>/, no .skreplay in the first cut, 1080p30 HUD hidden with audio) slice REN-130m: replay.open(), replay.export(...) in the script API.
- Done when: script API tests green
- Lead 2026-12-22: do SCR-70 (one paragraph) in the same branch.
