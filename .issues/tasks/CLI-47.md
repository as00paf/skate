id: CLI-47
title: Headless scene.run starts the online client (SCR-55 wiring)
status: doing
priority: P2
assignee: skate-cli
deps: SCR-55
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: apply the HeadlessPlayEngine hunk in docs/design/SCR-55.md 'Headless wiring' (agents/scripting): Online.start with project settings but serviceUrl only from SKATE_ONLINE_URL (never the live service), directory savesDir/Online, ScriptingSystem.waitForOnline = true, Online.shutdown() on close; once per NetSceneRun, not per engine. Merge agents/scripting first.
- Done when: a CLI test shows a leaderboard top list reaching the script callback through scene.run against a fake service.
