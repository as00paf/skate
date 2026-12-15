id: TLG-89
title: Build queue run lane: launch the editor or a game, capture screenshots and video
status: doing
priority: P1
assignee: skate-tooling
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (human 2026-12-14: agents may open windows on this machine to test for real) add a builder lane (build.sh run) that starts the editor or an exported game from a worktree's build, one window session at a time, with a timeout, and saves screenshots and an optional video in the job directory; agents never call gradlew directly. Document it in the agent files' build section.
- Done when: build.sh run launches the editor and a game in turn, captures a PNG and a short video, closes them, and a test covers the lane's argument handling.
