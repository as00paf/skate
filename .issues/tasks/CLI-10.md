id: CLI-10
title: CLI-5d: scene.record (frames, contact sheet, mp4 via ffmpeg when on the PATH)
status: doing
priority: P1
assignee: skate-cli
deps: CLI-9
note: 
created: 2026-12-14
updated: 2026-12-15
---
- Do: slice CLI-5d of docs/design/CLI-5.md (approved 2026-12-14; on master after round 60b-30, meanwhile ../skate-worktrees/cli/docs/design/CLI-5.md); Question A decided by the lead: use ffmpeg from the PATH, else write frames and the contact sheet and say mp4 needs ffmpeg.
- Done when: scene.record writes frames and a contact sheet, and an mp4 when ffmpeg is present; tests.
