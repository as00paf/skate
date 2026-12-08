id: TLG-40
title: skate pack --stats prints the pack index stats
status: doing
priority: P3
assignee: skate-tooling
deps: AST-32
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from AST-32, AST-18 §2) add a 'skate pack --stats <project>' CLI option printing PackIndexStats.measure(...).format() for a project's game.bin.
- Done when: a CLI test prints the stats for a packed sample; tools:cli tests green.
