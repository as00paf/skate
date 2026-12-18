# GUI-44: The engine stops injecting PauseMenu, InventoryScreen and ContainerScreen into every game

Status: **approved** by the lead with the human's answers (2026-12-17); see *Decisions*. Done when: the design is approved; a scene without those components gets no such
entities in Play; templates and samples that used them still show them.

Human, 2026-12-17: "That's a bug in the engine. Those should be in the games. I think that probably comes from a
misunderstanding or confusion about how those things should work."

## Audit (master b6113fd2c)

| Where | Today |
|---|---|
| `Engine.uiSystems()` (`engine-runtime/.../core/Engine.kt` ~507) | Always registers `PauseMenuSystem`, `InventoryScreenSystem`, `ContainerScreenSystem`, binds `InventoryScreen.ACTION` (Tab / gamepad) for every game, and wires `UiInputSystem.onPause = pauseMenu::open` (Escape / gamepad Start). |
| `PauseMenuSystem` (`ui/PauseMenu.kt`) | Builds its own tree (`PauseMenu.create()`) in its constructor and `scene.addChild`s it on every playing frame (`attach()`); removes it on Stop so it stays out of the editor's pre-play snapshot. |
| `InventoryScreenSystem` (`ui/InventoryScreen.kt`) | Same pattern: its own tree, attached to every playing scene. Opens on the inventory action for the controlled character that has an `InventoryComponent`. The `Skater` prefab adds an `InventoryComponent`, so every skate game gets an inventory screen. |
| `ContainerScreenSystem` (`ui/ContainerScreen.kt`) | Same pattern; opens on `ContainerOpened` (an `open` interactable with an inventory). |
| `GameMain` / Android `EngineGame` (`pauseMenuOpen`) | `GameLoop.backPressed` toggles the menu, `GameLoop.paused` (app to background) opens it. Both go through `getSystem<PauseMenuSystem>()`. |
| `SpawnLoadingSystem` | Reads `pauseMenu.isOpen` so it never lifts the player's pause. |
| Templates | Every template relies on the injected pause menu; `TemplatePauseMenu` only picks which rows show (`game.settings.json` `hiddenEntries` / `hiddenOptions`, editable in Project Settings > Game, `SetPauseMenuEntryShownCommand`). Inventory: Skate (`Skater`) and Feature Showcase (items area). Container: Feature Showcase (chest). |
| Saves | `GameSaves` stores only participant sections and terrain, never scene objects, so a menu tree that lives in the scene does not end up in save games. |

So the confusion: the engine treats three **game screens** as engine services. Every scene of every game gets three
hidden canvases in Play, and the inventory action is bound in games that have no inventory.

## Design

The engine keeps the screens as **ready-made widgets**, like Button or Slider. A game opts in by putting one in its
scene. The systems stay registered but do nothing until the playing scene holds the matching component. They never
create entities in the scene.

### 1. Marker components (GUI, `engine/ui/**`)

- `PauseMenuComponent`, `InventoryScreenComponent`, `ContainerScreenComponent`: data-only, no fields at first,
  registered in `ComponentType` and the serializer (rule 1: an architecture guard requires the registration; the ECS
  owner reviews those two files).
- Each goes on the **root** of its screen's tree (the object that holds the `UICanvasComponent`).

### 2. The tree is scene content, authored once from the factory

- `UiKind` gains `PAUSE_MENU`, `INVENTORY_SCREEN`, `CONTAINER_SCREEN`. `UiFactory.create` returns today's
  `PauseMenu.create()` / `InventoryScreen.create()` / `ContainerScreen.create()` tree plus its marker. The editor's
  *Create > UI* menu lists `UiKind.entries`, so the three show up there. The CLI/MCP `create_ui --kind PAUSE_MENU`
  gets them through the same `EntityOps.createUi` (rule 15, no second implementation).
- The tree is saved with the scene, so the game owns it: it can move, restyle, translate or delete rows. Rows the
  system looks up by name (Resume, Restart, SaveLoad, Language, Quit, Volume) are optional: a missing row counts as
  hidden. `hiddenEntries` / `hiddenOptions` in `game.settings.json` keep working as they do (no churn in Project
  Settings, the export or the tests that use them).
- A marker added on its own (Add Component, `add_component`) with no children: the system builds the default tree
  under it **at Play** and removes it at Stop, as today's attach/detach does. Then a bare marker still works and is
  never saved with generated children.
- Dynamic rows (game option rows, inventory slot buttons) are still built at runtime under the authored panel. The
  editor restores the pre-play snapshot on Stop, so they never reach the saved scene.

### 3. Systems bind instead of inject

- Each system finds the scene's first object with its marker on `init(scene)`, and again when the scene's structure
  changes (the same cached-scan pattern `PauseMenuSystem.syncOptions(scan = true)` uses). It never calls
  `scene.addChild` with its own tree. No marker: `isOpen` stays false, `open()` does nothing, `update` returns at once.
- `attach()` / detach-on-Stop and the "never in the pre-play snapshot" logic go away (except for the bare-marker case
  above).
- `InventoryScreen.bindDefaults` (the Tab / gamepad inventory binding) runs only when the scene has an
  `InventoryScreenComponent`, so a racing game has no inventory key.

### 4. Engine wiring (`Engine.uiSystems`, GUI code in a shared file, rule 1)

- The three systems stay in the list. They are inert without their marker, which is cheaper and safer than
  registering systems per scene (scene switches, Restart, editor Play/Stop already re-`init` them).
- `UiInputSystem.onPause` stays `pauseMenu::open`, which is a no-op without a menu (see §5 for what else happens).
- `SpawnLoadingSystem` keeps reading `pauseMenu.isOpen` (false without a menu).

### 5. Pause hook when the game has no pause menu (`GameMain`, Android `EngineGame`, `GameLoop`)

- `pauseMenuOpen` keeps its API. Without a menu the getter is false and the setter does nothing, so Escape, gamepad
  Start, Android back and going to the background do not freeze the game.
- So that a game without the stock menu can still pause, the engine publishes **`PauseRequested`** (script event
  `game.pause_requested`, payload `{source}`: `key`, `back` or `background`) for each request to pause, menu or not
  (`Engine.requestPause`; `GameLoop.Target.pauseRequested` for back and background). Scripts get it through
  `ctx.events.on`.
  Scripts also need a way to freeze the game for their own pause screen: `ctx.game.paused` (get/set, the same
  `Engine.setPaused` the menu uses). That is scripting API → `NEEDS SCR` (question 3).

### 6. Templates and samples (slice 44b; the template files belong to SMP, changed under rule 1 for this feature)

- Every template's generated scenes get a Pause Menu object (`UiFactory.create(UiKind.PAUSE_MENU)`); `TemplatePauseMenu`
  keeps picking the rows.
- Skate (`MainScene`) gets an Inventory Screen (the `Skater` has an inventory and the human tested it there). The
  Feature Showcase gets Pause Menu + Inventory Screen + Container Screen in its items area.
- Racing, FPS arena, Parkour, Big Island, Marble Run, Tetris, Empty: pause menu only.
- AI kit: `skate-game-ui` skill, `components.md`, `operations.md` and the ui-designer agent say how to add the three
  screens (`create_ui --kind PAUSE_MENU`) and that a scene without them has none.
- Existing projects on disk: no upgrade (decision 2). CrashBang! adds its own pause menu (CB-3).

### 7. Tests (unit only)

- `UiFactory` builds each screen with its marker; marker + tree round-trips through the serializer.
- Each system: a scene **without** the marker gains no entities in Play (the Done-when); with the marker it binds to
  the authored tree, a deleted row counts as hidden, a bare marker gets the default tree at Play and loses it at Stop.
- The existing `PauseMenuSystemTest`, `InventoryScreenSystemTest`, `ContainerScreenSystemTest`, `TemplatePauseMenuTest`,
  `FeatureShowcaseItemsTest`, … put the screen in their test scene (a helper, `sceneWith(UiKind.PAUSE_MENU)`) instead of
  relying on injection. Test files stay where they are.
- Templates: each template scene holds a Pause Menu; Skate and Showcase hold the expected screens.

## Slices (each ≤50 files, ≤2 domains)

| Slice | Content | Domains |
|---|---|---|
| **44a** | §1–§5 (markers, `UiKind`/`UiFactory`, systems bind, Engine/GameMain/EngineGame wiring, `pauseRequested` event) + unit tests updated to put the screens in their scenes | GUI (+ ECS registration files, rule 1) |
| **44b** | §6 templates, Feature Showcase, AI kit docs, `docs/testing/GUI-44.md` | GUI + SMP files (rule 1) |
| SCR-49 | `ctx.game.paused` for scripts (decision 3) | SCR |

44a alone would leave new projects without a pause menu, so 44a and 44b go to integration in the same round.

## Decisions (human, via the lead, 2026-12-17)

1. The screens live **in the scene**: *Create > UI*, saved and editable. A bare marker gets the stock tree at Play.
2. **No upgrade** of older projects: dropped entirely. The templates ship their own pause menus (44b); CrashBang! adds
   its own (CB-3).
3. **Yes**: the pause request event lands in 44a; `ctx.game.paused` is SCR-49.

## Questions for the human (answered above)

1. **Where does the screen's tree live?**
   - **(Recommended) In the scene**, created once from *Create > UI > Pause Menu* (or `create_ui`), saved with the
     scene and editable. A bare marker gets the default tree at Play. The game owns its screens, as the human said.
   - Marker only: the scene holds just the component; the engine still builds the stock tree at Play under it. Smaller
     change, but the game cannot restyle the screen, and the entities are still injected (only opt-in).
2. **Existing projects created before this change** (they rely on the injected menu):
   - **(Recommended) Upgrade the pause menu only**: when a project made before this version opens in the editor (or is
     loaded by the CLI), each scene without a `PauseMenuComponent` gets one stock Pause Menu, once (a scene format
     bump), and the log says so. Inventory and container screens are not added: that is the "racing game gets an
     inventory" bug.
   - No upgrade: old projects lose Escape-to-pause until the author adds the menu; the editor logs one hint per scene.
3. **Scripts pausing a game that has no stock menu**: add `ctx.game.paused` (get/set) and the `pauseRequested` event
   now (filed as an SCR follow-up)?
   - **(Recommended) Yes**: event in 44a (engine side), `ctx.game.paused` as an SCR follow-up. Otherwise a game without
     the stock menu has no way to pause at all.
   - Not now: a game that wants to pause uses the stock menu.

## Out of scope

- Restyling the stock screens or new screen types (title screen, game over).
- Per-scene `hiddenEntries` (stays project-wide in `game.settings.json`).
- Moving the pause/inventory/container code out of the engine: the logic needs engine services (saves, audio, locale,
  input contexts, inventory requests), so the engine keeps the widgets and the game decides whether to use them.
