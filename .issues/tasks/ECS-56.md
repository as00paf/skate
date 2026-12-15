id: ECS-56
title: SystemManager error hook so module systems run unwrapped
status: doing
priority: P2
assignee: skate-ecs
deps: SCR-31
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (SCR-31 NEEDS ECS) add an error hook to SystemManager (a system's exception goes to a handler that can disable it), so ProjectModuleHost can register module systems directly instead of in a wrapper; getSystem and runsAfter/runsBefore then work between module systems.
- Done when: tests show a throwing system disabled through the hook and ordering between two module systems; SCR adopts it in a follow-up line.
