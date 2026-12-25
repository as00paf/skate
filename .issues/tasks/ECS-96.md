id: ECS-96
title: Reset to Default does nothing for most components
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-24
updated: 2026-12-25
---
- Do: QA-51 A7-3, docs/audit/ux/qa-51/A7.md. Component.reset() is empty for 70 of 81 components and partial for 5; several overrides only clear run state. Separate the reset of saved properties to a new component's values from the clearing of run state.
- Done when: for every component with saved fields, component.reset gives the values of a new one, with undo, by one test over all components
