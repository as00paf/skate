id: ANI-79
title: Fix flaky PoseTrack_RecordingDoesNotAllocate
status: doing
priority: P1
assignee: skate-animation
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: PoseTrackTest.PoseTrack_RecordingDoesNotAllocate failed once in ANI-75's package run and passed on a class re-run. Find whether recording really allocates now and then or the measurement counts something else (JIT, class loading, ring growth), and make the test deterministic without raising the 64-byte limit. Check ReplayBuffer_RecordingDoesNotAllocatePerFrame for the same weakness.
- Done when: the cause is named in the commit and the class passes 20 runs in a row, also inside the animation package run.
