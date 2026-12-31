id: SMP-95
title: Rename the Tetris template to Falling Blocks
status: done
priority: P3
assignee: skate-samples
deps: 
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: human, 2026-12-31: Tetris is a registered trademark. Rename the template, its title screen, French title, ids, file and class names, docs, AI kit and tests to Falling Blocks (Blocs en chute). No old name kept as an alias. History (backlog archive, design notes) stays.
- Done when: git grep -i tetris finds only history; creating the template by its new name from the editor and the CLI works; its tests and the Android device test pass.
- Lead, 2026-12-31: d2b08aa6c accepted; lands with SMP-94.
