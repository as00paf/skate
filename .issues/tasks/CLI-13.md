id: CLI-13
title: AiKit MCP config on Windows (cmd /c skate-mcp) and installed-CLI docs intros
status: doing
priority: P1
assignee: skate-cli
deps: TLG-94
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (TLG-94 NEEDS CLI) AiKit writes .mcp.json and .vscode/mcp.json with command cmd, args [/c, skate-mcp] on Windows and command skate-mcp elsewhere; rewrite the intros of docs/cli.md and tools/mcp/README.md (CliDocs/McpDocs) for the installed skate/skate-mcp, not Gradle from the repo root.
- Done when: AiKitSyncTest covers both platforms and the docs intros describe the installed tools.
- EDT-196 note: project.create (CLI/MCP) still defaults to no AI files; CLI-5 says AI files on by default: make the CLI default match the editor wizard.
