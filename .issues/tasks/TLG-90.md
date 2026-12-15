id: TLG-90
title: TLG-85 S3: package move of skate into engine packages
status: doing
priority: P1
assignee: skate-tooling
deps: GPL-91, GPL-92
note: 
created: 2026-12-14
updated: 2026-12-15
---
- Do: slice S3 of docs/design/TLG-85.md (approved 2026-12-14; on master after round 60b-30, meanwhile ../skate-worktrees/tooling/docs/design/TLG-85.md) §6: scripted git mv, import rewrites, between rounds after a branch check.
- Done when: the com.pafoid.skate.game package is gone, build.sh full passes, guard allowlist shrinks.
- SMP-5 NEEDS TLG: tools/herdr/comment-scan.sh still names game/samples (under("game/samples", ...)); the paths are gone since SMP-5 (module-split.py already deleted by TLG-97).
