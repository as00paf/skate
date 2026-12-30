id: CLI-84
title: The MCP session's save removes what another program changed in the scene
status: doing
priority: P1
assignee: skate-cli
deps: EDT-353
note: 
created: 2026-12-25
updated: 2026-12-29
---
- Do: (docs/audit/ux/qa-51/A14.md A14-1, MCP half, tried once) skate op added an entity while an MCP session was open, and the session's save removed it. Use the check of EDT-353: refuse the save with a message that names the file and how to go on (reload, or overwrite on purpose).
- Done when: a test shows the save is refused after an outside change, and that both ways on work.
- EDT-353 is accepted (12f4cc058): set session.disk.ask, see DiskChanges.kt. While ask is null the session overwrites as before. Edits that write the project file at once must not fail midway. Review the EDT-353 changes to EditorSession, SaveOps, SceneOps, AudioOps and InputSettingsOps at the same time.
