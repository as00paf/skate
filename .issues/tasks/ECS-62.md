id: ECS-62
title: Project.online (OnlineSettings) wired into ProjectRuntime
status: doing
priority: P1
assignee: skate-ecs
deps: NET-24
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (NET-24 NEEDS ECS) var online: OnlineSettings = OnlineSettings() on Project; ProjectRuntime.apply sets OnlineConfig.settings = project.online and OnlineConfig.dataDirectory = defaultSaveDirectory(project.name).parentFile; reset() clears both. NET-24 is on agents/online: merge it.
- Done when: a test round-trips Project.online and checks apply/reset set OnlineConfig.
