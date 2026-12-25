id: ECS-94
title: Children and components added to a prefab instance are lost when the prefab changes
status: doing
priority: P0
assignee: skate-ecs
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: QA-51 A6-2, docs/audit/ux/qa-51/A6.md (agents/ux-reviewer 7f5dd78c3). Applying a change to a prefab rebuilds its other instances: a child, light or sound added to one of them disappears, and undo does not bring it back; a child deleted from an instance comes back. docs/design/ECS-23.md section 4 lists it as out of scope. Keep what the user added and removed on an instance through a rebuild, in the scene file too, or, if that needs a design decision, stop the loss first and say what is left.
- Done when: additions and deletions on an instance survive an Apply from another instance, a prefab edit in its tab, and save and reopen; undo restores the scene exactly; by test
