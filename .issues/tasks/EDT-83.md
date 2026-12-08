id: EDT-83
title: Git: "Merge into current" in the branch menu
status: doing
priority: P2
assignee: skate-editor
deps: EDT-79
note: 
created: 2026-11-28
updated: 2026-12-07
---
- Do: (EDT-79 design answer, 2026-11-10): merge another branch into the current one from the status-bar branch popup, using EDT-79's Conflicts dialog; needs its own design review (risk of losing work).
- Done when: A clean merge and a conflicting merge both work from the popup; tests.
- Design docs/design/EDT-83.md approved by the lead 2026-12-07 with the recommended answers: Q1 (a) fast-forward when possible; Q2 (a) clean merges commit by themselves; Q3 (a) no Undo merge in this task; Q4 (a) Abort Merge also for a conflicting Update Project. Slices 1-3.
