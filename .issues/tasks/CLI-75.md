id: CLI-75
title: Input timelines can press raw keys and buttons, not only actions
status: doing
priority: P2
assignee: skate-input
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: found by CrashBang! (CB-18): a timeline only taps actions, so no scenario can answer ctx.controls.listen or press a rebound key (CrashBang! had to post Windows messages from Tools/keys.ps1). Add raw keys, mouse buttons and gamepad buttons to the input timelines of skate run and skate test and their MCP counterparts, with the codes ctx.controls uses.
- Done when: a headless scenario rebinds an action through ctx.controls.listen with a raw key, then triggers it with that key; documented in the CLI docs and the AI kit.
