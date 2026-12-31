id: ANI-91
title: Skate animations worth looking at: study, references, own clips
status: doing
priority: P2
assignee: skate-animation
deps: 
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: human, 2026-12-31: the animations of the Skate sample must be pristine: the flick of the ankle in a kickflip must be visible. The push looks bad and is mongo (front foot pushes): the default must be a regular push with the back foot, mongo stays as an option. He expects tricks to look bad too and suggests rethinking the animations, based on real skate videos; he can find references. Study first: film every state and trick of the skater as picture strips from the side, front and at the feet (push, ride, carve, stop, ollie, each flip and shuvit, manual, grind, land, bail, get on, get off, call, fakie, goofy), judge each against real skating, and list what is wrong (feet off the deck, stiff arms and spine, no crouch, no flick, board and foot not in time). Then docs/design/<this task>.md: how to get there. Compare on ONE clip each, the regular push and the kickflip: (a) keyed by script in headless Blender on James's skeleton, body and board animated together with foot contacts (how CrashBang! makes its clips: docs/models/riders.md in crashbang-worktrees/modeler), (b) from video with the engine's own mocap (docs/mocap-setup.md) cleaned up afterwards. Flick, scoop, catch and shoulder turn are in the clip; the gameplay's timing and board spin follow the clip's marks or the other way round: say which. Bone names shared with the new default humanoid (AST-130). Goofy is a mirror. The tasks after the note: push and mongo option, ollie and flips, shuvits and spins, grinds and manuals, landings and bails, throw-down and jump on (GPL-152 wires it), each with picture strips next to a reference.
- Done when: the human has seen the two sample clips and chosen the way; the note is approved and its tasks are filed.
- References: ask the lead; the human was asked on 2026-12-31. Look only, never commit or trace from footage without a licence.
- References are in: /home/alex/skate-refs/ANI-91 (README.txt there): pushes, kickflip, heelflip, two ollies, throw-down. Other people's footage: study timing, weight and feet by eye and key our own; never commit, trace or motion-capture it for a shipped clip. So way (b), mocap, is only tried if the human films himself; the study compares against the references instead. The throw-down reference holds the board by the nose just before the throw: the carry is by the middle (GPL-152), so the hand slides.
- 2026-12-31: study and samples ready on agents/animation a5be9442c, reviewed by the lead, very good; not landed: waits for the human's look at kickflip.mp4 and push.mp4 and his answers to the note's three questions. Then its seven tasks are filed.
