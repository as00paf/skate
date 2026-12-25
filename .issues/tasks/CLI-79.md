id: CLI-79
title: Saving with skate or MCP reports success when the scene file could not be written
status: doing
priority: P1
assignee: skate-cli
deps: EDT-329
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: read in the code during EDT-329, not run: a headless scene.save or project.save answers Ok when the background write fails, for example on a full disk or a read-only file; the error is only logged. Reproduce with a read-only or locked file. Check that the editor window also tells the user and keeps the scene marked as changed.
- Done when: a failed write makes scene.save and project.save fail with the file and the reason, the scene stays marked as changed, and the editor shows it; by test
