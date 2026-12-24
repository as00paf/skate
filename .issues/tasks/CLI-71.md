id: CLI-71
title: skate's output is not UTF-8 when a program reads it
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: docs/audit/ux/qa-51/A3.md (agents/qa d43d1ce5b) A3-6: accents come out as Windows-1252 bytes in a file or pipe, so the JSON cannot be read. Check skate-mcp too.
- Done when: project.info of a project named 'Café Rider 2' is valid UTF-8 JSON through a pipe on Windows.
