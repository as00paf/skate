id: SCR-27
title: Wire ui.clicked and ui.focus_changed to the GUI events
status: doing
priority: P1
assignee: skate-scripting
deps: GUI-39
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: subscribe UiButtonClicked and UiFocusChanged to ScriptingSystem.uiClicked / uiFocusChanged (SCR-26 facades).
- Done when: a script test receives ui.clicked and ui.focus_changed from a real button.
