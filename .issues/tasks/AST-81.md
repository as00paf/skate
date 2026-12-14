id: AST-81
title: GameJarLocator dev-run path works with split module build directories
status: doing
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (TLG-61 design Q1a, approved by the lead 2026-12-13; docs/design/TLG-61.md §1.2 on agents/tooling, on master after round 60b-14a) §3.1: GameJarLocator assumes one build directory in dev runs; make it find classes across module output directories.
- Done when: a test covers the dev-run lookup with two module output dirs; export unchanged.
