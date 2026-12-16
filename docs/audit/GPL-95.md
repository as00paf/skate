# GPL-95: decisions on the GPL and unmapped gameplay rows of the cleanup report

Source: `docs/audit/cleanup-report.md` and `cleanup-candidates.tsv` (QA-50), after the TLG-90 package move
(`game/**` now lives in `engine/gameplay/skate/**`). Owner rule: keep every feature; delete only dead or test-only
code; wire unfinished features.

## GPL rows

| Row | Decision | Reason |
|---|---|---|
| `PrefabsGenerator.kt` unused imports (10 rows) | **fixed** | 9 imports still unused after the move removed (`Assets`, `SceneSun`, `Scene`, `CameraCycle`, `DayNightCycleComponent`, `EnvironmentComponent`, `GridLines`, `ScenePhysicsComponent`, `java.io.File`); the 10th was already used after TLG-90. |
| `SkateControllerConfig.kt:3` unused import | **fixed** | `locomotionOf` removed. |
| `SkateSystems.kt:5` unused import | **fixed** | `CharacterAnimationComponent` removed. |
| `SkateboardController` class | **deleted** (GPL-94) | Already gone before this task. |
| `Stance` enum | **deleted** | No reference left after GPL-94. Stance is tracked by `SkateStateComponent.fakie` and `PreferredStance`. |
| `FlickRecognizer.recognize(times, points)` | **deleted** | Test-only overload. `FlickRecognizerTest` now feeds the recognizer through `InputHistory`, as `SkateTrickInput` does. |
| `SkateItems.load` | **deleted** | A stale copy of `ItemSets.load`, which loads the `skate` set (registered by `SkateFeature`), the project's `Assets/Items/` and packed items. Its 6 test callers now use `ItemSets.load`. |
| `SkateCharacter.update(input, dt)` | **moved to tests** | Test-only. It is now an extension in the test fixture `SkaterRigs.kt`; the game runs `readIntent` and `advance` from two systems. |
| `SkateCharacter.standalone` | **moved to tests** | Test-only (10 test files): now `SkateCharacter.Companion.standalone` in `SkaterRigs.kt`. |
| `SkateCharacter.components` | **moved to tests** | Test-only: now in `SkaterRigs.kt`. |
| `SkateCharacter.writeAnimationParameters` (row at :207) | **split** | The `AnimParameters` overload was test-only and moved to `SkaterRigs.kt`. The lambda version is kept: `SkateStateSystem` calls it every frame. |
| `PrefabsGenerator.DEFAULT_SCENE` | **deleted** | Left over from when the generator built scenes. The scene name belongs to `SkateGameTemplate.SCENE_NAME`, which the 6 tests now use. |
| `SkateStateComponent.toConfig` | **moved to tests** | Test-only, as is its only main caller `SkateCharacter.config` (round-trip checks in `SkateCharacterTest`, `SkateSurfaceResponseTest`, `SkateWaterBailTest`, `BoardFlickTest`). Both are now in `SkaterRigs.kt`. |
| `SkaterPredictionStep.state` | **kept** | The read side of the replicated `NetState` slot layout, paired with `speed` (which `SkaterPredictionModel` uses). The networked skater is a multiplayer feature still waiting for game wiring (NET-01/02). |

## Unmapped gameplay, traversal, items and camera rows (`LEAD?`)

| Row | Decision | Reason |
|---|---|---|
| `SpotCameraTuning.kt:3` unused import | **fixed** | `GameObject` removed. |
| `TraversalDebugDraw` (test-only) | **wired** | An unfinished feature: new **Traversal → Debug Draw** option (`TraversalComponent.debugDraw`, EN/FR strings). `TraversalSystem` draws the sensor's reading through the engine's `DebugLines` (`Engine` passes the same sink as to AI and navigation). The sink type changed from the animation `IkDebugSink` to the gameplay `DebugLines`. Test: `TraversalDebugDrawSystemTest`; steps: `docs/testing/GPL-95.md`. |
| `ActionQuery.of` | **deleted** | No caller at all, tests included. Steps get their `ActionQuery` from `InputSampleSystem.actionsFor`. |
| `CameraInterpolator.applyPreset` | **deleted** | No caller, and `CameraManager` does not expose it (it also ignored the preset's zoom). Its test was removed with it. |
| `CameraInterpolator.lerpToPreset` | **kept** | Public engine API through `CameraManager.lerpToPreset` (FOV/zoom blends for game code), and `CameraManager.update` advances it every frame. |
| `Inventory.count`, `Inventory.room` | **kept** | Public inventory queries for game code (Kotlin `Code/` modules, TLG-93). `count` is the basic "how many" query; `room` is the free-space query that matches `add`. |
| `Inventory.wear` | **kept, needs wiring** | The only way into the durability feature (`ItemDef.maxDurability`, `ItemStack.durability` edited in the inspector, `ItemRemoved.broken` bound for scripts). Nothing wears items yet; follow-up proposed to the lead (an `InventoryRequest.Wear` handled by `InventorySystem`). |
| `StateMachine.onExit` | **kept** | Half of the generic state machine's enter/exit hook API (`exitHooks` runs on every transition); engine API for game code, tested. |
| `ActionPresets.unregister`, `ItemSets.unregister` | **kept** | False positives: `HookLedger` calls both when a project module unloads. |
| `WaterRespawns.enter` | **kept** | False positive: `RespawnSystem` calls it. |

## Clones

| Clone | Decision | Reason |
|---|---|---|
| `Climb.kt:202` / `Ledge.kt:197` (4 lines × 2) | **fixed** | Both now call `TraversalGoal.onWall`. |
| `DestructionDustSystem.kt:71` (ECS) / `SkateSurfaceParticles.kt:155` (34 lines, the pooled-burst expire/drop/destroy code) | **kept, cross-owner** | Fixing it needs a shared particle-burst pool in ECS code; proposed to the lead as `NEEDS ECS`. |
| `IkDebugDraw.kt:72` (ANI) / `TraversalSensor.kt:244` (the 3-line cross) | **kept** | Different sink types now (`IkDebugSink`, `DebugLines`); 11 lines across two owners. |
