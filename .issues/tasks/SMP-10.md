id: SMP-10
title: Drop the AI kit prose workarounds fixed by CLI-12
status: doing
priority: P1
assignee: skate-samples
deps: CLI-12
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (CLI-12 NEEDS SMP, agents/cli 29324c5c3) remove the workarounds in AGENTS.md, skate-scenes, skate-physics, skate-game-ui, skate-ship and skate-testing now that scene.run plays every system, prefab.spawn works headless, createPrimitive adds collider and body, DestructibleComponent is addable and project.setLanguages exists; the worked examples use the direct operations.
- Done when: AiKitProseTest and AiKitWorkedExamplesTest pass without the workarounds; golden docs/ai-kit regenerated.
