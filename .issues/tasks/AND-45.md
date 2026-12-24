id: AND-45
title: The nightly Android smoke test has been red for a week
status: doing
priority: P1
assignee: skate-android
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: Android smoke has failed every night since 2026-12-18. Last run 51611938692: ShowcaseScriptsTest.showcaseScripts_runFromDexAndLuaJ_withoutErrors expects the showcase's four .kts scripts and the instructions' one; the Showcase has more now. Do not count scripts by a fixed number. Check the earlier nights for other causes.
- Done when: the smoke workflow is green on demand, and adding a script to the Showcase does not break it
