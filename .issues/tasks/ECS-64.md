id: ECS-64
title: Leaving fullscreen gives a framed window at the project size, centred
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CB-5) WindowController.setFullscreen(false) in an exported game leaves the window borderless (popup style) at monitor size and moves it to 100,100, half off screen; it must restore a decorated window at the project's resolution (or the last windowed size), centred on the current monitor. Fullscreen->windowed->fullscreen round trip. Repro in docs/testing or the CB-5 report: export ../crashbang, pause > Display or F11, Win32 GetWindowRect 0,0-1920,1200 -> 100,100-2020,1300 style 970A0000.
- Done when: a GPU/window test toggles fullscreen off and reads a decorated window of the project size inside the monitor's work area; on again gives monitor size.
