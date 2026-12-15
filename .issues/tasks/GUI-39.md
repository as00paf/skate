id: GUI-39
title: Publish UiButtonClicked and UiFocusChanged on the scene EventSystem
status: doing
priority: P1
assignee: skate-gameui
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (SCR-26 NEEDS GUI) in engine/ui, publish UiButtonClicked(button: GameObject) wherever UiInputSystem calls onClick (pointer release and confirm) and UiFocusChanged(previous: GameObject?, focused: GameObject?) when focusedId changes, on the scene's EventSystem.
- Done when: tests assert both events fire for pointer, confirm and focus moves.
