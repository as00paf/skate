id: AND-30
title: Device scenario runs that log phone state and refuse fps when busy
status: doing
priority: P3
assignee: skate-android
deps: CLI-18
note: 
created: 2026-12-16
updated: 2026-12-17
---
- Do: (docs/audit/2026-12-16-testing-load.md §3 AND-a) build.sh android device --scenario <file>; result logs charging, thermal, foreground app; fps marked invalid when the phone is busy.
- Done when: a run while charging is marked 'fps not valid'.
