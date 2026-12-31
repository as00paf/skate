id: SCR-90
title: Script hot reload re-reads every source on the frame thread twice a second (BUG-048)
status: doing
priority: P1
assignee: skate-scripting
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: BUG-048 in docs/bugs.md, figures in docs/testing/QA-96.md. ScriptRuntime.checkForChanges reads the whole source of every running script, once per entity, on the frame thread: about 45 ms every 0.5 s in the Feature Showcase on Windows. No reload check at all in an exported game (desktop and Android player), where the pack cannot change. In the editor compare date and size once per path, off the frame thread; read the source only when they changed. Hot reload while playing keeps working, also for shared/imported scripts if it covers them today.
- Done when: a test shows an exported game never checks and that several entities with one script cost one check and no source read while nothing changed; the existing hot reload tests are green; before/after time of the check in the Feature Showcase is in the bug's entry, and BUG-048 is marked fixed.
