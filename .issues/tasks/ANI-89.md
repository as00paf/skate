id: ANI-89
title: Replay: cheaper pose capture on the mobile tier
status: doing
priority: P3
assignee: skate-animation
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: QA-96 (docs/testing/QA-96.md) found that the replay recorder's PoseTrack inverts the bone matrices of every skeleton 30 times a second: 0.17 ms a frame on the desktop, a tenth of the rise in a build without JIT. Make the capture cheaper (skip skeletons that did not move, avoid the inversion), or let the mobile tier record less often. Measure first; close as not worth it when a release build gains nothing.
- Done when: before/after capture time is recorded and replays still look the same (existing replay tests green).
