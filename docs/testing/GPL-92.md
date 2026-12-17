# GPL-92: the skate HUD is deleted (TLG-85 slice S2)

What changed: the engine no longer adds a skate HUD. `SkateHudSystem`, `GameUi`, `ControlHints`,
`PrefabsGenerator.spawnHud`, the **Control hints** pause option and the HUD and hint strings (EN/FR) are gone. The
Feature Showcase overlay loses its prompt text and breath meter (the HUD drove them; §10 of `docs/design/TLG-85.md`).
`TrickCompleted` is now published by `SkateStateSystem` (once per landed air trick, score 0), so a game can still
build its own HUD from it. `BreathChanged` and `InteractionFocusChanged` are still published.

## Steps

1. Create a new project from the **Skate** template (or open an existing one and regenerate MainScene; old scenes
   that still hold a `HUD` canvas keep it as plain, empty UI).
2. Open `MainScene`. In the Hierarchy there is **no `HUD`** object.
3. Press Play. Ride (W, Space), land an ollie and a kickflip (Space, then J + A in the air):
   - no trick name, combo line, balance meter or control hint appears on screen;
   - riding, tricks, manuals and grinds work as before.
4. Press Esc: the pause menu shows Resume, Restart, Save/Load, Language, Frame rate, **Controls**, **Input**, Quit,
   Volume. There is **no "Control hints: On/Off"** row.
5. Open the **Feature Showcase** template project. The overlay keeps its header, legend, toolbar, widget panel and
   minimap; there is no `PromptText`, `BreathLabel` or `BreathMeter` under `[UI] Canvas`. Swimming (Swim area) and
   picking up the hat (Items area, F) still work, with no prompt or breath meter on screen.

## Covered headlessly

- `SkateTrickCompletedTest`: a landed kickflip publishes one `TrickCompleted`; a bailed flip publishes none.
- The Skate template's `Scenarios/swim.scenario.json` (`skate test <project>`): on the real MainScene the skater swims
  in the basin and climbs back out with the board.
- `SwimBreathTest`: the breath drains with the head under water and refills, with its `BreathChanged` events.
- `PrefabsGeneratorTest`: MainScene's objects have no `HUD`.
- `TemplatePauseMenuTest`, `PauseMenuParityTest`: the pause menu rows of every template, with no hints option, the
  same in editor Play and the exported game.
- `FeatureShowcaseTest`: the overlay groups without the prompt and breath nodes.

Steps 3 to 5 (the running editor) were not run by the agent.
