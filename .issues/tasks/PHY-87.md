id: PHY-87
title: Fix flaky RuntimeBreakTest Refracture_PiecesBreakAgain_UntilTheDepthLimit
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: find why the refracture test failed once on PR #265's CI (passed on #266 and locally) and make it deterministic.
- Done when: the test passes 20 runs in a row and the cause is named in the commit.
