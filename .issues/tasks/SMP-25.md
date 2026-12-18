id: SMP-25
title: GUI-38f: Feature Showcase 'Screen ratios' station
status: doing
priority: P2
assignee: skate-samples
deps: GUI-38, ECS-60, TLG-141, EDT-208
note: 
created: 2026-12-17
updated: 2026-12-18
---
- Do: docs/design/GUI-38.md §5: corner HUD on a useSafeArea canvas with maxAspect 21/9, centred panel on an EXPAND canvas, FIT camera framing a marked board; sign tells the tester to cycle the viewport presets; docs/testing/GUI-38.md.
- Done when: a headless showcase load test asserts the station's corners stay inside the root rect at 9:19.5 and 32:9.
