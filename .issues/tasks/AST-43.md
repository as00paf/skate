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
- Human decisions 2026-12-05: Q1 settings next to the jar (a); Q2 CHANGED: a checkbox 'Pack data inside the game file' that also applies to the exe target (b); Q3 CHANGED: CREDITS.txt inside the jar only (b); Q4 skate-assets makes the ExportWizardWindow change, EDT reviews (a).
