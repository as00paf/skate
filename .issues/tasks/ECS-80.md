id: ECS-80
title: Delete the unused SceneAction.*Requested and ProjectEvent.SaveAsRequested event types
status: done
priority: P3
assignee: 
deps: QA-83
note: 
created: 2026-12-21
updated: 2026-12-22
---
- Do: from EDT-269 (agents/editor 05044b318): the editor no longer publishes SceneAction.*Requested (it calls SceneControls directly); SceneAction.ImportRequested (FileMenuBuilder) and ProjectEvent.SaveAsRequested have no subscriber. Delete them and their publishers (rule 8).
- Done when: types gone, tests green.
- Lead 2026-12-22: dispatch after QA-83 (agents/qa 58f7f0e76) is on master; deleting these types also removes their rows from EditorActionModel.requestTypes.
- Folded into EDT-270 (lead 2026-12-22): both types live in editor/events and EDT-270 splits ProjectEvent.
