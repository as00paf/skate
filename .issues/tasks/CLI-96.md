id: CLI-96
title: scene.capture takes its input events inline in a batch file, as its help says
status: doing
priority: P3
assignee: skate-cli
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: the help of scene.capture says input takes events "inline as a JSON array", but in a skate batch file an array is refused with "'input' must be a string" (CB-15; repro: {"op":"scene.capture","args":{"scene":"Bluebird","input":[{"frame":10,"action":"cb.steer","value":1}]}}). Accept the array in batch and MCP, for every operation with the same kind of argument.
- Done when: a test runs that line in a batch, and the help is true for the command line, batch and MCP.
