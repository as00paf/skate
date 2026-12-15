id: SMP-8
title: CLI-5 SMP-c: the six user-side agent bodies
status: doing
priority: P1
assignee: skate-samples
deps: SMP-6, SMP-7
note: 
created: 2026-12-14
updated: 2026-12-15
---
- Do: slice SMP-c of docs/design/CLI-5.md (approved 2026-12-14; on master after round 60b-30, meanwhile ../skate-worktrees/cli/docs/design/CLI-5.md) (gameplay programmer, level designer, UI designer, technical artist, playtester, release engineer).
- Done when: the six agents render for Claude Code and Copilot and pass the sync test.
- SMP-7 NEEDS SMP-6: the hub's 'skate run . then skate op logs.list .' advice never shows the run's logs (each skate op is a new session); use one skate batch with scene.run and logs.list.
