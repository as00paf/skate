id: INP-44
title: Skate controls as in EA Skate by default, without a pop button
status: doing
priority: P2
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: human, 2026-12-31: 'I want the controls for the skate template to be the same controls as EA Skate by default so poping wont be done by pressing a button.' Our Flick-it scheme is a start; compare it move by move with the official controls of EA's Skate 3 and the new skate. (gamepad, and keyboard and mouse of the PC version; name the sources), in a short note docs/design/<this task>.md. To cover at least: right stick back = crouch, seen on the character, flick = pop, direction = trick; one push button per foot, so that regular or mongo follows from stance and button; steer, brake, manual, grabs, spins, get off and call the board, camera on the board. Keyboard and mouse get the same idea with the mouse as the stick (Space no longer pops in the default scheme); the Buttons scheme keeps its pop button. Then build it after the lead's approval, with docs/controls.md, the how-to-play panel (EN, FR) and Key Bindings.
- Done when: note approved; binding and gesture tests; the Skate template is playable with gamepad and with mouse and keyboard from the start to a landed kickflip by the panel's text alone.
- Human, 2026-12-31, narrows this: 'for the skate template, I think we should focus on one control scheme for now so we should forget about mouse and keyboard support for the actual skateboarding'. So: gamepad only for riding, one scheme (EA Skate). No mouse flick, and the keyboard's riding keys (push, steer, ollie, flip, manual) go. The Feet and Buttons schemes are no longer offered and get no more work; their code may stay switched off, 'for now' is his word. Walking, menus and camera keep keyboard and mouse. A player without a gamepad gets a clear message when he steps on the board (EN, FR). Panel, docs/controls.md, Key Bindings and the Input and Controls entries of the pause menu follow. This replaces the keyboard and mouse parts of Do and Done when: playable with a gamepad from the start to a landed kickflip by the panel's text alone. Automatic tests drive actions or a scripted pad, not keys. Check who else uses the riding keys: Feature Showcase, MainScene, scenarios, input scripts, docs.
- Lead-assigned to skate-gameplay, who wrote the present scheme (GPL-81) and knows the skater; skate-input reviews the bindings.
- Lead, 2026-12-31: note approved with its three recommendations; the lead checked the kickflip's direction in the Skate 3 manual (page 2: back, then up-right). Goofy mirrors the stick, A right foot and X left foot, grabs wait for clips (ANI-105). The human was told and may still change 1 and 2: keep each in one place.
