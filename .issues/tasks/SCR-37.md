id: SCR-37
title: ProjectModuleHost adopts the SystemManager error hook; delete GuardedSystem
status: todo
priority: P2
assignee: 
deps: ECS-56, SCR-36
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (ECS-56 NEEDS SCR, agents/ecs 1d4112d97) GuardedEngineHooks.system calls systems.addSystem(system, onError = {...; SystemErrorAction.DISABLE}) instead of GuardedSystem; conflict check by systems.systems.firstOrNull { it::class == type }; ledger cleanup calls removeSystem then runCatching { destroy() } reporting failures; delete GuardedSystem and its note.
- Done when: ProjectModuleHostTest looks systems up directly, asserts !enabled and isFailed for a throwing system, and orders two module systems by runsAfter.
- CLI-14 NEEDS SCR: ProjectModuleHost.lastErrors is not cleared when apply returns Unchanged (a rebuild back to the loaded key after a failed build).
