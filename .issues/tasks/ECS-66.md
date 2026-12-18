id: ECS-66
title: ECS-65a: Nesting option on ComponentQuery, GameObject world accessors, indexed findMountObject, InputSampleSystem
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: Design: docs/design/ECS-65.md (on agents/ecs until merged), the System table row of your domain; follow-up 1. Nesting (OUTERMOST/ALL) on ComponentQuery / System.query, GameObject world-pose accessors, Scene.findByName index, findMountObject on it, InputSampleSystem OUTERMOST.
- Done when: tests in ComponentQueryTest; a system acts on an object nested one group deep and moved.
