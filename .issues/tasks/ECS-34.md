id: ECS-34
title: Undo commands resolve objects by GUID so they survive prefab instance rebuilds
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-06
updated: 2026-12-06
---
- Do: (ECS-23 design §5 Q3, human 2026-12-06) undo/redo commands hold direct component references, so after Revert/Apply/prefab Save rebuilds an instance its older entries become no-ops; make commands resolve their target object and component by GUID at execute time.
- Done when: a test edits an instance, reverts it, and undo of the earlier edit applies to the rebuilt instance; ECS and editor command tests green.
