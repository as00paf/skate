id: TLG-36
title: integrate.sh: find the main checkout with git rev-parse --git-common-dir
status: doing
priority: P2
assignee: skate-tooling
deps: 
note: 
created: 2026-12-05
updated: 2026-12-06
---
- Do: (NEEDS from skate-integrator, round 48f) tools/herdr/integrate.sh resolves the main checkout with --show-toplevel, so run from a worktree it creates skate-worktrees/skate-worktrees/integration; use --git-common-dir so any worktree uses ../skate-worktrees/integration.
- Done when: running the script from agents/integrator and from the main checkout uses the same integration worktree; a script test or dry-run check.
