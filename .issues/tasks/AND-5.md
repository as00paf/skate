id: AND-5
title: AND-4: Android input backend (gamepads, touch as UI pointer)
status: todo
priority: P2
assignee: 
deps: AND-3, INP-24
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) gamepads (InputDevice axes, buttons, hot-plug, rumble with VibratorManager) into the existing gamepad model; touch as UI pointer events only (INP reviews).
- Done when: tests map Android key and motion events to engine gamepad state; hot-plug works on the emulator.
