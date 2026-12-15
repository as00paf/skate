id: AND-22
title: Showcase on the Pixel 8 Pro dropped below 30 fps (29.1, 24.8) after round 60b-29
status: done
priority: P2
assignee: skate-android
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (AND-18 finding) find the regression or run-to-run variance since AND-20's 33.9/32.8 fps (suspects: REN-100 now renders local shadows, REN-98 ShadowBlock UBO); tune the mobile tier or ask REN via NEEDS.
- Done when: two device runs on 10.0.0.249:34159 record >=30 fps.
- Human (told skate-android directly, 2026-12-14): Android is good enough for now. Debug drawing off on Android; last valid run 26.2 fps (charging, warm). Closed; reopen as a new task when Android perf is picked up again.
