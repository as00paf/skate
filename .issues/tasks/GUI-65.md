id: GUI-65
title: WeaponUiSystem writes computed visibility into the edited scene
status: doing
priority: P3
assignee: skate-gameui
deps: GUI-63
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from GUI-63: WeaponUiSystem sets the visibility of the ammo and crosshair widgets in edit mode, so an editor save can write it. Keep the computed visibility out of the saved fields as GUI-63 did (an unsaved value read through UIElementComponent.shown), and check the other UI systems for the same pattern.
- Done when: a test with ammo and crosshair widgets runs editor frames, saves, and no UI element differs from the file.
