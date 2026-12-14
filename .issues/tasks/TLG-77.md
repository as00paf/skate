id: TLG-77
title: Builder: tree_state ignores docs/** and *.md; optionally build the commit snapshotted at submit
status: doing
priority: P2
assignee: skate-tooling
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: tree_state() in tools/herdr/builder.py hashes only paths that can change the build (exclude docs/**, *.md). Optional second step: snapshot the tree at submit (git stash create) and build that.
- Done when: a builder_test case that edits docs/x.md during a run reports no tree_changed warning; a .kt edit still does.
