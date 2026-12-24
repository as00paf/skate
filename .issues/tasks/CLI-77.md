id: CLI-77
title: skate batch --dry-run undoes files that other programs write in the project meanwhile
status: doing
priority: P0
assignee: skate-cli
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: found in CB-20: skate batch . x.jsonl --dry-run > .work/out.txt leaves the file empty, because the dry run puts the whole project folder back as it was, whatever wrote to it. An editor, a script or a git command that saves at the same time loses its work. Put back only what the run itself wrote (or run on a copy), and check the MCP server's dry run and every other place that restores a project folder.
- Done when: a file another program creates, changes or deletes in the project during a dry run keeps that state, and the run's own changes are undone, covered by a test
