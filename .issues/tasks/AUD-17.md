id: AUD-17
title: Looping audio restarts before the clip ends
status: doing
priority: P1
assignee: skate-audio
deps: 
note: 
created: 2026-11-29
updated: 2026-11-29
---
- Do: (human 2026-11-29): in the Feature Showcase, audio with loop enabled restarts before the clip finishes. Reproduce (likely loop point/buffer length or streaming restart), fix, and check streamed and non-streamed sources.
- Done when: A looping source plays to its full end before restarting, streamed and not; regression test.
