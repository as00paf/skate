id: ECS-20
title: Engine.kt: register the item, appearance and attachment systems (GPL-27)
status: doing
priority: P2
assignee: skate-ecs
deps: ECS-19
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (NEEDS from GPL-27): in `engine/core/Engine.kt`, register `InventorySystem` (shared `ItemDatabase`, `slotsOf = SkeletonConfigs::slotsOf`), `AppearanceSystem` (`loadModel = assetsManager::loadModel`) and `BoneAttachmentSystem` (and `playerMotionSystem.listenTo(eventSystem)` if ECS-18 missed it), then remove the temporary registrations in `SkateGameplay.install`. Mark `Equip:*` children runtime-only (`GameObject.isRuntimeOnly`, ECS-19) so they are never saved (design Q3).
- Done when: Every game gets inventory, appearance and attachments; equipped items are never saved; tests.
- Also (GPL-27 final): register `HealthSystem(eventSystem, items)` and `InteractionSystem(eventSystem, pressed = { reader.wasActionPressed(Interaction.ACTION) })`, sharing the `ItemDatabase` with `InventorySystem`, and the `Interaction.PRESET` action preset (`Interaction::bindDefaults`); then remove the temporary registrations in `SkateGameplay.install` and `SkateGameplay.register`.
- Deps: ECS-19 (needs the GPL-27 checkpoint, round 38)
