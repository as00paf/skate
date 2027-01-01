id: SCR-95
title: Scripts can set the Music and Effects volumes
status: done
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: from CB-17: ctx.game has only masterVolume. Give scripts the volume of each mixer bus (Music, Effects and the others the mixer has), kept between runs like the master, in Kotlin, Lua and TypeScript, so that a game's options menu reaches the engine's own sounds too (runners, landings). The pause menu's own volume rows and these must agree.
- Done when: a script test sets both, they survive a restart, an engine sound on the Effects bus follows; docs and AI kit; named what skate-gamedev may delete in Assets/Scripts/Music.kts.
- From CB-17 step 2: also give a script's audio source its pitch (read and set; the runners fake it by fading between two loops).
- Lead, 2026-12-31: be275ead9 accepted; lands when batch 103 is green.
