id: ECS-88
title: StatsComponent can be added from Add Component and component.add
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from SCR-72: ComponentRegistry registers StatsComponent with addable = false although it has an inspector (StatsInspector) and commands (StatsCommands), so users can only get stats from the Showcase or a hand-edited scene. Make it addable; check the generated AI kit and docs, and that stats can then be added and edited in the inspector and through the CLI and MCP.
- Done when: a test adds the component, adds a stat, saves and reloads it; the registry, AI kit and docs tests are green.
