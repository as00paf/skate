id: AST-43
title: Single-jar game packaging review
status: doing
priority: P2
assignee: skate-assets
deps: AST-40
note: 
created: 2026-11-28
updated: 2026-12-05
---
- Do: (human, Discord 2026-11-17): review game packaging and allow `game.bin` and everything else to be packaged inside the game jar (one file to ship), keeping the separate-file mode if it helps patching or streaming (AST-40). Design note first.
- Done when: An export option produces a single runnable jar; tests.
