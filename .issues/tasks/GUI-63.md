id: GUI-63
title: Map and minimap layout writes computed values into the edited scene
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from ECS-85: in edit mode the map and minimap layout writes computed positions, sizes and visibility into UIElementComponents and UIMapMarkerComponents, so an editor save changes about 70 UI elements nobody edited. Keep computed layout out of the saved fields.
- Done when: a test opens the Feature Showcase, runs editor frames, saves, and no UI element differs from the file.
