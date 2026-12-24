id: SCR-81
title: Scripts can read and set a UI slider
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: from SMP-61 (agents/gameui 19ebc9960), a rule 15 gap: there is no ScriptUiSlider and no value-changed event, so a script-driven settings screen needs - / + buttons. Add the slider's value, range and enabled state to the script API with a changed event, for Kotlin, Lua and TypeScript, and use it for the volume row of the Showcase settings screen.
- Done when: the Showcase settings screen has a volume slider driven by a script, by mouse, keyboard and gamepad.
