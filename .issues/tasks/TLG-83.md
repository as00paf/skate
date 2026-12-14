id: TLG-83
title: herd.sh: no default agent kind/worktree mode for agents it starts implicitly
status: done
priority: P3
assignee: skate-tooling
deps: 
note: 
created: 2026-12-13
updated: 2026-12-14
---
- Do: herd.sh reads kind and worktree mode from a committed herd config (or from the running agents) instead of copilot/no-worktree defaults; or herd.sh --builder-only.
- Done when: herd-setup.test.sh: a bare herd.sh with one agent missing starts it like the others, never in the main checkout.
- Lead: after merge, update GameEngine.md (herd.sh example block ~line 132) to say herd.sh follows the running herd, then tools/herdr/herd.conf (claude, worktrees).
