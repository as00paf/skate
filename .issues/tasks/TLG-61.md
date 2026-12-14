id: TLG-61
title: Android export (TLG-12 slice 2b): move to :engine-runtime / :engine-desktop modules
status: doing
priority: P2
assignee: skate-tooling
deps: INP-29, NET-18, SCR-23, AST-81
note: 
created: 2026-12-08
updated: 2026-12-13
---
- Do: (docs/design/TLG-55.md 2b, approved by the lead 2026-12-08: Q1 a, Q2 a root stays the editor, Q3 a real directories) one pure git-mv commit into engine-runtime/ and engine-desktop/, gameJar from the three outputs, tools keep project(":"); the lead merges it between rounds and every worktree merges master.
- Done when: the three modules build, the guard passes, the game jar class list is unchanged and the editor runs; full suite green.
- Design approved by the lead 2026-12-13: Q1a (seam cuts first: INP-29 NET-18 SCR-23 AST-81), Q2a (interim LWJGL jars in :engine-runtime accepted), Q3a (TLG changes the 57 path-reading tests in one mechanical commit). The move runs in a quiet window the lead schedules.
