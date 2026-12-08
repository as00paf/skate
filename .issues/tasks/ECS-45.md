id: ECS-45
title: Register OceanComponent (Add Component) and warn about a second Ocean
status: doing
priority: P3
assignee: skate-ecs
deps: REN-39
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from REN-39) register OceanComponent as a component type in Add Component; scene validation warns about a second Ocean, since only the first is used (REN-29 §3.5). Merge agents/render.
- Done when: tests add an Ocean through the registry and get a warning for a second one; ECS tests green.
