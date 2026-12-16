id: AND-28
title: Android smoke fails on master (runs 49690062125, 49701275966, 49708759729)
status: doing
priority: P1
assignee: skate-android
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: the android-smoke workflow on master has failed at 'Instrumented tests' since 2026-12-16 01:08 UTC (3 runs). Find which test fails and why (gh run view --log-failed / the uploaded reports), fix it if it is yours, or report NEEDS <PREFIX> with the cause.
- Done when: the cause is named with evidence; the fix (or the owner's task) exists; the emulator instrumented tests pass locally (build.sh android smoke or equivalent).
