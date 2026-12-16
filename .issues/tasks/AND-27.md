id: AND-27
title: Device fps tests: require thermal 0, power-save off and our app in front
status: todo
priority: P2
assignee: 
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (REN-109 NEEDS AND) ShowcasePlayerTest's fps check (and ToneCurveFpsTest) waits for thermal status 0 and power-save off, or records the run as invalid; the device lane checks no other app is in the foreground before a run.
- Done when: tests for the precondition logic; an invalid run reports why instead of failing the fps check.
