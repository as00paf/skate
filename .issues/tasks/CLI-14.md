id: CLI-14
title: TLG-93 S5: code.build and code.status operations; headless module loading
status: doing
priority: P1
assignee: skate-cli
deps: SCR-31
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slice S5 of docs/design/TLG-93.md (approved 2026-12-15: Q1 A whole public :engine-runtime API, Q2 A live reload in Play; §13 lead decisions accepted) §8: CodeOps (code.build, code.status) as CLI ops and MCP tools, HeadlessEditorSession loads the module at open, scene.run fails on module or project-script errors, parity guard entries.
- Done when: skate op code.build exits non-zero on a compile error with path:line; tests through CLI and MCP.
