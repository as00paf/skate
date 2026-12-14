id: TLG-82
title: Pre-push hook: refuse non-fast-forward pushes to integration/* and master
status: doing
priority: P3
assignee: skate-tooling
deps: 
note: 
created: 2026-12-13
updated: 2026-12-14
---
- Do: tools/herdr/hooks/pre-push, installed by install-hooks.sh.
- Done when: a test pushes a rewritten branch and is refused; a new branch and a fast-forward pass.
