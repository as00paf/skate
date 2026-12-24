id: CLI-76
title: A failed skate batch undoes files other programs saved meanwhile
status: doing
priority: P1
assignee: skate-cli
deps: CLI-74
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: from CLI-74 (agents/cli 9197e51b6): a real batch that fails partway still compares the whole project folder with a snapshot (ProjectRollback) and undoes every difference, so a scene the editor saved meanwhile goes back to its old content and new files are deleted. Undo only what the batch did, for example by running it on the dry run's copy and bringing its changes back only when it succeeds; a file both sides changed is reported, never overwritten silently.
- Done when: a test shows files another process creates or changes during a failing batch keep their content, the batch's own changes are gone, and a successful batch still saves everything; no clear slowdown on a large project.
