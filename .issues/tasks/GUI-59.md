id: GUI-59
title: Replay J: pause menu Replay entry and Replay screen
status: doing
priority: P2
assignee: skate-gameui
deps: ECS-79, REN-133, GPL-115, AST-107
note: 
created: 2026-12-21
updated: 2026-12-22
---
- Do: docs/design/REN-130.md (agents/render fce74b6a8; approved 2026-12-21: state ring buffer, own minimal LGPL FFmpeg as a separate program using OS encoders, opt-in Build Settings option on in Skate, Videos/<Game>/, no .skreplay in the first cut, 1080p30 HUD hidden with audio) slice REN-130j: PauseMenu.REPLAY, Replay screen (timeline, speed, camera, HUD toggle), export preset picker, progress and done screens, strings in every language, gamepad navigation.
- Done when: reachable from the Skate pause menu; export runs from it; UI tests green
- Lead 2026-12-22: write exports through AST-107's VideoStore (agents/assets b9c7eddf7): begin, encode into file, publish; show NotEnoughSpaceException as a translated message; call deleteLeftovers at game start.
