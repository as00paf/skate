id: TLG-88
title: skate-gamedev agent and the CrashBang! repo
status: doing
priority: P1
assignee: skate-qa
deps: CLI-6, TLG-87, QA-50
note: 
created: 2026-12-14
updated: 2026-12-17
---
- Do: (phase 61, docs/plans/phase-61.md) create a private GitHub repo for CrashBang! (lead creates it with gh), the skate-gamedev agent file (works only inside the game project, uses only the AI kit, editor, CLI, MCP and docs, never engine source; reports engine gaps as NEEDS <PREFIX>), its herd.sh entry and worktree-free setup; the project is made with New Project from a master build.
- Done when: herd.sh starts skate-gamedev in the CrashBang! checkout and it can run skate validate and skate run there.
- Lead 2026-12-17: the human created github.com/as00paf/crashbang (public, default branch main, not empty). Lead-assigned to skate-qa so skate-tooling can do the TLG-106 moves.
