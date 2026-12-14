id: NET-19
title: PlatformServicesProvider: import ServiceConfigurationError (rule 14b)
status: doing
priority: P1
assignee: skate-online
deps: NET-18
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (QA-43 NEEDS NET) engine/platform/PlatformServicesProvider.kt:22 names java.util.ServiceConfigurationError fully qualified; QA-42's guard fails once agents/online meets master. Import it.
- Done when: KotlinCodeQualityGuardTest green with master + agents/online.
