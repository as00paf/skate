id: CLI-81
title: Other project settings set in a session may not reach its later runs
status: doing
priority: P2
assignee: skate-cli
deps: CLI-80
note: 
created: 2026-12-25
updated: 2026-12-25
---
- Do: found by skate-cli in CLI-80 by reading the code, not tested. scene.run, capture and replay export play on a second engine that reads the project from disk and is reused for the session. Check input mappings, collision layers and physics settings: change each in a batch (with and without --dry-run) and in a long session, then run. Prefer one way to hand the session's project settings to the run engine over a fix per setting.
- Done when: a later run in the same session uses each project setting changed before it, saved or not, by test; or the task records which ones already work.
