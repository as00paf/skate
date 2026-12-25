id: CLI-80
title: project.setRandomSeed in a dry-run batch does not change later scene runs
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-24
updated: 2026-12-25
---
- Do: found by skate-gamedev in CB-13. In ../crashbang (copy it first): skate batch . x.jsonl --dry-run with setRandomSeed 1, scene.run, setRandomSeed 2, scene.run gives the same ctx.random values in both runs; saved to the project the seed works. The kit's skate-testing skill says to set the seed before comparing runs. Find out whether batch without --dry-run and the MCP server have it too.
- Done when: a later scene.run in the same session uses the seed set before it, dry-run or not, by test; the skill's text is right
