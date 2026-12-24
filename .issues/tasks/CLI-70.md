id: CLI-70
title: skate.bat fails with long arguments: 83 jars on one command line
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: docs/audit/ux/qa-51/A4-1.md (agents/ux-reviewer ca90da79a) A4-3. The classpath takes 7,668 of Windows' 8,191 characters. Use a classpath file or a manifest jar; same for skate-mcp.bat.
- Done when: project.export with 15 excluded scenes runs from the installed skate.bat.
