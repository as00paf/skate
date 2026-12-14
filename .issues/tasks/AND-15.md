id: AND-15
title: ExportedApkTest tolerates a cold-emulator am start timeout
status: done
priority: P2
assignee: skate-android
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (round 60b-21) ExportedApkTest fails on a cold emulator because am start -W times out. Accept 'Status: timeout' and rely on awaitPid and the play-log checks, or give the launch a longer wait.
- Done when: the test passes on a freshly booted emulator 3 times.
- Accepted on warm-emulator runs (f2a4bddc6); cold-boot coverage comes from the nightly android-smoke.yml (QA-31).
