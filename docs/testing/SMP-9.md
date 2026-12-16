# SMP-9: Feature Showcase game code (`Code/`) demo

What changed: a new Feature Showcase project has a `Code/` folder with the game's own code:

- `Code/Spinner.kt` and `Code/ShowcaseGame.kt` (Kotlin game module): a `Spinner` component, the system that turns it,
  and a pause menu option **Spin: slow / normal / fast**;
- `Code/Coins.lua` (Lua project script): a `Coin` data component and a system that collects coins.

Three gold coins, `[Surfaces] Coin 1` to `3`, float in the Surfaces area straight ahead of the skater. They spin, and
the skater collects them by riding through them. A new HUD label, `TrickLabel`, shows the name of each air trick the
skater lands. The user guide is `docs/user/game-code.md`.

Checked headless by the agent: `FeatureShowcaseGameCodeTest` writes the real `Code/` files, saves and reloads the
real showcase scene, compiles and loads the code with the engine's module host, then plays its systems on an engine.
It checks that the coins' Spinner is a missing type until the code compiles and is then restored, that the coins turn
at 180 degrees/s and 4 times faster with **Spin: fast**, that the option and the system go away when Play stops, and
that the Lua system removes a coin the skater reaches, leaving the others, and shows **Coins: 1 / 3** on
`CoinLabel`, and that the count starts again with each Play. `FeatureShowcaseHudTest` checks that a
`trick.completed` event shows the trick's name and hides it 2.5 s after the last trick.

Checked by eye by the agent: the showcase sample exported (pack only, `game.bin` holds `skate/code/module.jar` and
`Code/Coins.lua`) and run with `tools/herdr/build.sh run game --bin`. Screenshots at 20, 20.25 and 20.5 s show the
three gold coins ahead of the Surfaces skater turning (face on, then edge on), with no script error in the log. Not
run by the agent: the steps below in the running editor (the pause menu, riding the skater, the HUD labels), which
need input.

## Steps (editor)

1. Create a **new** project from the **Feature Showcase** template (an existing showcase project has no `Code/`
   folder). Open its scene.
2. Check: the **Project** window shows a `Code` folder with `Coins.lua`, `ShowcaseGame.kt` and `Spinner.kt`. The
   status bar shows **Compiling Code/…** (about 5 s the first time after starting the editor), then **Code/ ready**.
3. Click **Surfaces** in the area legend. In the Hierarchy, select `[Surfaces] Coin 1`. In **Properties** it has a
   **Spinner** component (**Defined in Code/ (showcase.Spinner)**, *Degrees per second* 180) and a **Coin**
   component (*Value* 1, *Radius* 0.9, *Collected* off). If you looked before the compile ended, Spinner showed
   **Missing type showcase.Spinner**; it turns into a Spinner by itself once the code is compiled.
4. Press **Play**. The three gold coins (on their edge, 0.6 m up, in a line ahead of the skater) spin around the
   vertical axis, half a turn per second.
5. Open the pause menu (**Esc**, gamepad **Start**): it has a **Spin: normal** button. Click it: **Spin: fast**, and the coins spin 4
   times faster; click again: **Spin: slow**. Close the menu. Stop Play and press Play again: the choice is kept.
6. Take control of `[Surfaces] Skater` (**T**), then press **C** twice to reach `[Surfaces] Camera`. Get on the board
   and ride straight ahead (towards the coins). Each coin you pass through disappears; under the trick label, in
   gold, **Coins: 1 / 3**, then **2 / 3**, **3 / 3** appears (French: **Pièces : 1 / 3**), and the Console logs
   **coin collected: 1**, **2**, **3**. Walking through a coin collects it too.
7. Ollie and do a flip trick in the air (see the Controls panel for your control scheme). When you land it, bottom
   centre of the screen, under where the breath meter shows, reads the trick's name in yellow (**Kickflip**,
   **Heelflip**, …) for about 2.5 seconds.
8. Stop Play: the coins are back in their places and the count is hidden. Press Play again and take a coin: the
   count starts again at **Coins: 1 / 3**.
9. Hot reload: open `Code/Spinner.kt` (double-click it: Script Editor). In `SpinnerSystem.update`, change
   `rotation.y + spinner.degreesPerSecond` to `rotation.y - spinner.degreesPerSecond` and save (Ctrl+S). The status
   bar shows **Compiling Code/…**, then **Code/ ready**. Press Play: the coins spin the other way. Put the `+` back
   and save.
10. French: switch the game language to French (pause menu > Language). The button reads **Rotation : normale /
    rapide / lente**, and the trick names come from the French game table (most are the same words, e.g. **Kickflip**).

## Not covered

- The editor only reloads `Code/` when a `.kt` file changes: an edit to `Coins.lua` alone is picked up after a
  `.kt` save or when the project is reopened.
- The exported game: the agent only watched the coins spin (no input in the run lane); the steps above are in the
  editor.
