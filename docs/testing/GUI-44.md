# GUI-44: The pause menu, inventory and container screens belong to the game (human test)

What changed:

- The engine no longer adds a pause menu, an inventory screen and a container screen to every scene in Play. A
  scene has one only when it holds it: **UI > Pause Menu**, **UI > Inventory Screen** and **UI > Container Screen**
  (right-click in the Hierarchy or the viewport) put the stock screen in the scene as ordinary UI, saved with it.
- The templates ship the screens they use: every template's scenes have a **PauseMenu**; Skate's `MainScene` also
  has an **InventoryScreen**; the Feature Showcase has all three (named `[UI] ...` there).
- **UI > Text** and the other widgets never go into a game screen by default: without a selected parent they go
  under the scene's first ordinary canvas (or a new one).
- A game without a pause menu: Escape, gamepad Start and Android back do nothing by themselves, and scripts get the
  event `game.pause_requested` to open their own pause screen.
- Projects created before this change get no upgrade: add **UI > Pause Menu** to their levels by hand.

## Steps

1. **Feature Showcase** (new project, Feature Showcase template), scene `FeatureShowcase`. In the Hierarchy, the
   top level now lists `[UI] PauseMenu`, `[UI] InventoryScreen` and `[UI] ContainerScreen` (hidden canvases; select
   one to see its **Pause Menu** / **Inventory Screen** / **Container Screen** component in the Inspector, in the UI
   section).
2. Press Play, then Escape: the pause menu opens and the game freezes; Escape again resumes.
3. Still in Play, in the items area: press T on `[Items] Player (T, then F picks up, B opens the equip screen)` to
   take control, then B: the inventory screen opens. Close it (Escape), walk to `[Items] Chest` and press F: the
   container screen opens. Stop.
4. **A scene without the screens**: in the same project, create a new scene (File > New Scene), add a cube, press
   Play, press Escape and B. Nothing opens, nothing freezes, and the Hierarchy shows no `PauseMenu`,
   `InventoryScreen` or `ContainerScreen` during Play. Stop.
5. In that new scene, right-click in the Hierarchy: **UI > Pause Menu**. A `PauseMenu` object appears at the top
   level. Press Play, then Escape: the menu opens. Stop.
6. Expand `PauseMenu > Panel` and delete the `Restart` row. Press Play, then Escape: the menu opens without
   Restart, and Resume, Language, Volume and Quit still work. Stop, then undo the delete (Ctrl+Z).
7. **Racing** (new project, Racing template): its scene has `PauseMenu` only. In Play, Escape opens the menu; B opens
   nothing.
8. **Skate** (new project, Skate template), `MainScene`: `PauseMenu` and `InventoryScreen` at the top level, no
   `ContainerScreen`. In Play, B opens the skater's inventory screen.
9. **CLI** (optional): `skate op entity.createUi --scene <scene> --kind PAUSE_MENU` in a project adds the same
   `PauseMenu` object; `--kind INVENTORY_SCREEN` and `--kind CONTAINER_SCREEN` add the other two.

Not run by the agent: Android back and the app going to the background (no device). The unit tests cover them:
`GameLoopTest` (back and background reach the game before the menu opens) and `PauseRequestTest`.
