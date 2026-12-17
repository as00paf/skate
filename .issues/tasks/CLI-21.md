id: CLI-21
title: Capture waits for terrain streaming to settle before each shot
status: doing
priority: P2
assignee: skate-cli
deps: REN-114
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (REN-114 NEEDS CLI) in GlRenderHost's capture, after settle() wait until the terrain streamers have no loads pending, and again before each shot when the camera moves, so background chunk loading can't change a shot.
- Done when: a capture test over streamed terrain gives identical shots across three runs; capture timeouts reported if streaming never settles.
