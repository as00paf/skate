id: TLG-94
title: CLI-5 TLG: skate and skate-mcp launchers in the editor distribution, on the PATH
status: doing
priority: P1
assignee: skate-assets
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: slice TLG of docs/design/CLI-5.md (approved 2026-12-14; on master after round 60b-30, meanwhile ../skate-worktrees/cli/docs/design/CLI-5.md); verify engine defaults resolve from an installed CLI outside the repo.
- Done when: an installed editor puts both on the PATH and skate validate works in a folder outside the repo.
- CLI-7 NEEDS TLG: the kit's .mcp.json and .vscode/mcp.json run skate-mcp with no path; on Windows the launchers are .bat files that MCP clients may not start without cmd /c: confirm or adjust the command.
