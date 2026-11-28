id: TLG-23
title: Feature Showcase and MainScene: round 38–39 demos and water audio control
status: doing
priority: P1
assignee: skate-tooling
deps: TLG-17, ECS-21, REN-43, EDT-90, GPL-27, ANI-19, AUD-15
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (human, 2026-11-18): update the Feature Showcase and MainScene so every round 38–39 feature has a labeled demo there instead of requiring the human to build a scene themselves. Specifically:
  1. **Water audio (AUD-15)** — once AUD-15 lands, the pool's `WaterComponent` will have audio fields; set them to their defaults in `nature()` so they are visible in Properties from day one. Do not add a separate `AudioComponent` for this.
  2. **ECS-21 FirstPersonCamera demo** — add a labeled `[Camera] FirstPerson` entity with a `FirstPersonCameraComponent` in the showcase (not the default camera; a secondary one the user can select to test that inspector edits reach the Game Viewport on the next frame).
  3. **REN-43 grey rock scatter / terrain with biomes** — the showcase's terrain area (or a new "Terrain" area if none exists) must have a small streamed terrain with at least one scatter rule using the engine's default rock material so the grey rocks are visible in Play and the editor.
  4. **EDT-90 water and wind** — the Nature pool already has a `WaterComponent`; make sure the `EnvironmentComponent` on the scene has a non-zero wind value and the wind-cycle button cycles visibly.
  5. **GPL-27 skater hat and glasses** — these belong in `MainScene` (skateboarding-specific). Confirm the default skater in `MainScene` equips a hat and glasses from `Assets/Items/` and they are visible at startup; update `PrefabsGenerator` if needed.
  6. **ANI-19 clothing remap** — `MainScene`: add a second NPC skater (or use the existing one) with a skinned clothing mesh that is remapped by bone name so the tester can see it working.
  7. **TLG-17 existing pool** — verify the pool, floating props, ball and log all appear on a fresh New Project (run `ProjectLifecycleEndToEndTest` or equivalent); fix any missing references.
- Done when: A fresh New Project opens `FeatureShowcase` and `MainScene`, presses Play, and every item above is present and working; `ProjectLifecycleEndToEndTest` passes or failures are pre-existing in `docs/bugs.md`; tests updated.
