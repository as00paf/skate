id: AUD-44
title: Music goes on, quieter, while the game is paused, and across scenes
status: done
priority: P2
assignee: skate-audio
deps: 
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: from CB-17: pausing the game stops every sound and a script's play() does nothing until it resumes; music also stops at each scene load and cannot be continued, because a script audio source has no playback position. Sounds marked to play during pause (default for the Music bus: decide in the design, say it in the DONE line) go on, a pause may lower them; a source may live on across a scene load, or be continued at its position. Engine games that rely on silence during pause keep it for effects.
- Done when: tests: a source allowed during pause keeps playing and can be started and faded there, the others stop and resume where they were; the same song goes on over a scene load without a gap; script API and Inspector (EN, FR), docs.
- Lead, 2026-12-31: 6b5ed58dd accepted. For skate-gamedev after the reinstall: drop Music.kts's pause ducking and hand-made fades, Keep across scenes on the takes that go on, Volume while paused 1 on the title scene.
