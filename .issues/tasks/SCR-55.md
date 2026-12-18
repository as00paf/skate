id: SCR-55
title: ctx.leaderboards works in headless runs (scene.run, skate test) and has a documented test double
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CB-4) in scene.run / skate test, ctx.leaderboards never sends a request nor runs its callback, even against a local fake service URL (game shows 'Leaderboard: loading...'); make the online client run in headless play, and document how scenarios test leaderboards without the live service (a test-only service URL or a built-in fake), in docs/scripting-api.md and the kit.
- Done when: a headless scene.run test against a fake service gets the top list in the script callback; the doc names the test approach.
