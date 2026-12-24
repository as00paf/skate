id: CLI-67
title: ReplayToolTest expects .mp4 to be refused on Windows
status: done
priority: P2
assignee: 
deps: 
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from round 67f: ReplayToolTest (tools:mcp) fails on Windows since REN-134 made .mp4 a valid replay format; it passes in Linux CI. Correct the stale expectation, or delete the check if it is trivial (GameEngine.md rule 5).
- Done when: tools:mcp tests pass on Windows.
- Resolved by QA-86 (d35992e51), which deletes the class.
