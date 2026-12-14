id: AND-19
title: Release the engine when PlayerActivity closes
status: doing
priority: P2
assignee: skate-android
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (AND-17 finding) the engine stays in memory after PlayerActivity finishes. Shut it down in onDestroy (when isFinishing) and release GL, audio and asset caches.
- Done when: a test or device check shows the engine and its GL context released after the activity finishes, and relaunching the activity starts cleanly.
