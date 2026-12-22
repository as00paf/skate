id: ECS-80
title: Delete the unused SceneAction.*Requested and ProjectEvent.SaveAsRequested event types
status: todo
priority: P3
assignee: 
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: from EDT-269 (agents/editor 05044b318): the editor no longer publishes SceneAction.*Requested (it calls SceneControls directly); SceneAction.ImportRequested (FileMenuBuilder) and ProjectEvent.SaveAsRequested have no subscriber. Delete them and their publishers (rule 8).
- Done when: types gone, tests green.
