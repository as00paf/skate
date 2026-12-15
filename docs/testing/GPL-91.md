# GPL-91: skate mechanics built into the engine (TLG-85 S1)

What changed: skating is switched on by the engine itself, like swimming. `SkateGameplay` is gone, and so are its calls
in the editor (`Main.kt`), the CLI/MCP session, the desktop game (`GameMain`) and the Android player (`EngineGame`).

- The engine finds the skate feature (`SkateFeature`) as a `java.util.ServiceLoader` service of the engine runtime
  (`BuiltInFeature`, `BuiltInFeatures`). Until the TLG-85 S3 package move, the `engine` package cannot name the
  `game` package, so the engine finds the feature at run time.
- `Engine` registers it when it is built (components, skate action presets, the skate item set, the skater prediction
  model), and the registries register it before anyone reads them. `Engine.start` installs its systems after its own.
- Without a skater in the scene the skate systems match no entity and do nothing.
- Add Component lists Skate State, Skate Combo and Skate Trick Input under **Gameplay** (beside Swim), not **Game**.

Nothing else should look different. The skate HUD is still there; S2 deletes it.

## Steps (editor)

1. Start the editor, create a new project from the Skate template (or open an existing one) and open `MainScene`.
2. Press Play. Expected: the Skater skates as before: push (W), steer, ollie (Space), tricks, bails, the landing
   look, surface sounds and particles, and the bail craters in the sand. The trick HUD still shows.
3. Stop. Select any object, click Add Component, open **Gameplay**. Expected: Skate State, Skate Combo and Skate Trick
   Input are listed there, and the **Game** group no longer shows them.
4. Open another template's project with no skater (Parkour or FPS arena) and Play. Expected: it plays as before.
5. Pause menu (Esc) in the Skate project: the Controls options (control scheme) are still there.

## Steps (desktop export)

1. In the Skate project, File > Export > Desktop, then run the exported game.
2. Expected: the game starts in `MainScene` and the Skater skates as in editor Play (step 2 above).

## Covered headless

- `SkateFeatureTest`: the engine runtime lists `SkateFeature` as a `BuiltInFeature` service. The component, action
  preset, item set and prediction model registries hold skate with no entry-point call. `BuiltInFeatures.install` adds
  the eight skate systems once, even when called twice. A scene with a walker and a prop but no skater: after 10 frames
  every installed skate system has matched 0 entities and nothing was spawned. A skate component then wakes the skate
  camera's query, so the check is not vacuous.
- `AddComponentMenuTest`: the three skate components are in Gameplay.
- `SkateInputContextTest.builtInSkate_AddsTheSkatePreset...`: `ActionPresets.applyTo` applies the skate preset with no
  register call.
- The skate, MainScene, Add Component, swim and locomotion tests that used to call `SkateGameplay.register()` now run
  without it.

Not run by the agent: the editor steps 1-5 and the desktop export (running GUI). This builder has no `run` lane yet.
