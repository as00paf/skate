id: GUI-66
title: FPS 105h: damage flash, low-health vignette, white-out, moving map markers
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: docs/design/GPL-105.md (approved, read its Decisions first) slice 105h; overlays are UI images, no new post pass.
- Done when: each overlay shows on its event and is gone after its time; a marker follows a moving enemy and hides when it is removed.
