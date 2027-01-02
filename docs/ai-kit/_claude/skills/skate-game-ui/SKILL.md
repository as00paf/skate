---
name: skate-game-ui
description: "Runtime game UI: canvas, layout, widgets, focus and gamepad navigation, fonts, HUD, menus, the Pause Menu a scene adds and localization. Use for HUD, menus, strings and other in-game UI. Not for editor windows, which a game cannot change, or game rules (skate-scripting)."
---

# Skate Game UI

Game UI is entities in the scene: a **canvas** entity (`UICanvasComponent`) with UI elements below it in the
hierarchy (`UIElementComponent` plus one widget: text, image, button, slider, progress bar, list, text input, map).
It draws on top of the game camera's view, in the exported game and in editor Play. There is no separate UI file format.

## Building UI

- `entity.createUi --kind <KIND>` creates a ready-made element: `CANVAS`, `PANEL`, `TEXT`, `IMAGE`, `BUTTON`,
  `SLIDER`, `PROGRESS_BAR`, `LIST`, `TEXT_INPUT`, `MAP`, `MAP_MARKER`. Without `--parent` it goes under the scene's
  first canvas (one is created when there is none); `--parent Canvas/Panel` nests it. The game screens `PAUSE_MENU`,
  `INVENTORY_SCREEN` and `CONTAINER_SCREEN` go at the scene's top level (see below).
- New elements are named after their kind (`Canvas/Text`, `Canvas/Button`); the op prints that path. Rename each one
  right after creating it (`entity.rename`), because scripts find UI by name and two `Text` siblings are ambiguous.
- `entity.setUiRect` places it; `component.set` sets widget fields (`UITextComponent` `key`, colours, font size).
- `skate op scene.entities . --scene <scene>` lists the tree with paths, to check what you built.

## Layout model

- Canvas units, origin **top-left, y down**. The canvas scales a reference size (`referenceWidth` x
  `referenceHeight`, default 1920 x 1080) to the window: `scaleMode` `SCALE_WITH_SCREEN` (default) with `match`
  (0 follows width, 1 follows height, 0.5 both), or `CONSTANT_PIXEL`, `CONSTANT_PHYSICAL`.
- **Anchors** (`anchorMinX/Y`, `anchorMaxX/Y`) are 0..1 fractions of the parent rect. Min = max anchors the element
  to one point: `0,0` top-left, `0.5,0.5` centre, `1,1` bottom-right. Min < max stretches it.
- **Pivot** (`pivotX/Y`, 0..1) is the point of the element placed at the anchor. Set it equal to the anchor for
  corners: a score in the top-right corner has anchor `1,0` and pivot `1,0`.
- `x`, `y` offset the pivot from the anchor. `width`, `height` are the size; on a stretched axis they are added to
  the anchor span, so a negative value insets (`-40` = 20 units margin each side).
- A **layout group** on a parent (`UIElementComponent.layout`: `kind` `VERTICAL`, `HORIZONTAL`, `GRID`, padding,
  `spacing`, `alignX/Y`, `fillCross`, `columns`, `cellWidth/Height`) places the children; their anchors are ignored
  and their size is the preferred size. Use it for menus and lists.
- `zOrder` sorts siblings, then their order in the hierarchy (`entity.reorder`; the last one is on top). `sortOrder`
  sorts canvases, `opacity` fades a subtree, `visible` hides it.
- Check every screen at 16:9, 21:9 and 4:3: anchor HUD items to the corners they belong to, not to the centre.

## Text and languages

- A `UITextComponent` never holds the visible text. It holds a **key** into `Assets/strings.properties`
  (`hud.score=Score  %s`) and its translations `Assets/strings_<lang>.properties` (`strings_fr.properties`).
- `args` fill the `%s` placeholders in order (an arg `@items.sword` is that key's text); so do a button's `labelArgs`.
  `quantity` picks a plural form: the key is a base of `.one`, `.other`, `.few`... variants; the count is the first arg.
- `\n` in a string starts a new line, aligned on its own by `alignX`. Long text does not wrap: break it yourself.
- New projects already have `Assets/strings.properties` and `Assets/strings_fr.properties`.
  `text.set --key hud.score --text "Score  %s"` writes one text (add `--language fr` for a translation, after the
  default text), or edit the files with your file tools.
  A missing key draws `!!key!!`. `text.list --missing true` names the keys that currencies, shops, quests, skills,
  achievements and weapons use and that have no text yet.
- A new project offers English and French, and the exported game starts in the language of the player's PC when it is
  offered, else in the first one. `project.setLanguages --languages en,fr,de` changes the languages (only once each
  `strings_<lang>.properties` exists); `--startup en` always starts in that one, `--startup system` goes back to the
  PC's. `project.setGameLanguage --locale fr` switches the game's current language in `game.settings.json`; the
  exported game then starts in it too.
- `{action:<id>}` in a text is the action's current key or button, by the device in use and after a rebind:
  `hint.jump=Press {action:jump}` reads "Press Space" or "Press A". An unknown id stays as written.
  When the whole sentence differs on a gamepad, add a second string with the suffix `.gamepad`
  (`hint.look.gamepad=...`): it replaces `hint.look` while a gamepad is in use.
- `fontPath` takes a font asset (`Assets/Fonts/...`, `engine:Fonts/...`); `asset.setFontImport` sets how it imports.
- Text over a changing background takes an outline (`outlineWidth`, `outlineColor`) or a drop shadow (`shadowX`,
  `shadowY`, `shadowColor`), never dark copies of the element. The outline stops at about a tenth of `fontSize`.

## Making UI react

From a script (skate-scripting), a text element is a `ScriptUiText`: set its `key`, `args`, `color`, `visible` and the
outline and shadow fields above. Any element or canvas is a `ScriptUiElement` (`getComponent("UiElement")` in Lua and
TypeScript): `visible` shows or hides it with everything below it (a hidden panel's buttons cannot be clicked or
focused), `interactable` greys it out, `focused` tells whether it has the focus and `focus()` gives it the focus. A
message shown later (a win text) starts hidden: set `visible` to false in the scene and to true from the script, so it
does not cover the edit view.

```kotlin
fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)
fun ui(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiElement::class)
fun showLevels(ctx: ScriptContext) {
    ui(ctx, "MainPanel")?.visible = false
    ui(ctx, "LevelsPanel")?.visible = true
    ui(ctx, "Level1Button")?.focus()
}
onUpdate { ctx, dt -> text(ctx, "ScoreText")?.args = listOf(ctx.state["score"]?.toString() ?: "0") }
```

## Menus: options and Continue

UI reads only these project actions (rebind them in the project's input actions, never read raw keys):
`ui.up`/`ui.down`/`ui.left`/`ui.right` (arrows, d-pad, left stick), `ui.confirm` (Enter, A), `ui.cancel` (Esc, B),
`ui.next`/`ui.prev` (Tab or RB, LB) and `ui.pause` (Esc, Start).

Buttons talk to scripts: a click, a tap, or `ui.confirm` on the focused button sends the `ui.clicked` event with the
button's entity; the arrows move the focus between buttons. Build the menu from `BUTTON` elements, name each one, set
its `UIButtonComponent` `labelKey` to a string key, and react by name. Tick `UIElementComponent` `initialFocus` on the
menu's first button: it takes the focus each time the menu shows, so `ui.confirm` alone works. `ctx.game` changes the
stock Pause Menu's saved settings: `masterVolume` (0 to 1), `frameRate` (text, one of `frameRates`), `fullscreen` (only
an exported game switches), the volumes `musicVolume`, `effectsVolume` and `uiVolume` (0 to 1, saved too, no row there) and `setLanguage("fr")` (false for a bad code); `quit()` closes the game or stops Play.

```kotlin
// MainMenu scene: one script on the canvas.
onCreate { ctx ->
    ctx.events.on("ui.clicked") { click ->
        when ((click as ScriptUiClick).entity.name) {
            "NewGameButton" -> { ctx.saves.data["at"] = null; ctx.scene.load("Level1") }
            "ContinueButton" -> if (ctx.saves.load("slot1")) ctx.scene.load(ctx.saves.data["level"] as? String ?: "Level1")
            "OptionsButton" -> ui(ctx, "PauseMenu")?.visible = true  // the engine's options page, see Pause menu
            "QuitButton" -> ctx.game.quit()
        }
    }
}
```

`ctx.saves.data` is the game's own values (numbers, text, booleans, `Vector3f`, lists, maps), shared by every script
across scenes, written into every slot (`ctx.saves.save` and the pause menu's Save) and put back by `ctx.saves.load` and
the pause menu's Load. A slot does not remember the scene, so keep the level's name in the data.
`ctx.saves.exists("slot1")` tells whether there is anything to continue. The level reads the data when it starts, and
again on `saves.loaded` (sent after every load, the pause menu's too):

```kotlin
// Level1: the player's script. `save` is an action in the project's input actions.
fun restore(ctx: ScriptContext) =
    (ctx.saves.data["at"] as? Vector3f)?.let { ctx.entity.getComponent<ScriptRigidBody>()?.teleport(it) }
onCreate { ctx ->
    ctx.saves.data["level"] = "Level1"
    restore(ctx)
    ctx.events.on("saves.loaded") { restore(ctx) }
}
onUpdate { ctx, dt ->
    if (ctx.input.wasActionPressed("save")) {
        ctx.saves.data["at"] = Vector3f(ctx.entity.transform.position)
        ctx.saves.save("slot1")
    }
}
```

(`import org.joml.Vector3f` at the top.) Lua and TypeScript use `saves.get(key)`, `saves.set(key, value)` and
`saves.remove(key)` for the data. The button labels are string keys like any other text.

## Pause menu, inventory and container screens

A scene has a pause menu only when it holds one. Create > UI > Pause Menu or `entity.createUi --kind PAUSE_MENU` adds
the stock menu (Resume, Restart, Save/Load, Language, Display, Frame rate, Quit, Volume); it opens on `ui.pause`
(Escape, Start) and Android back. Each level that pauses needs its own. Display (Fullscreen / Windowed, exported games
only) saves the `"engine.fullscreen"` choice of F11 and Alt+Enter. Its text ships in English and French (`pause.*`,
`display.*`, `frameRate.*`; your `strings.properties` key wins). Hide rows with `project.setPauseMenuEntryShown --entry
SaveLoad --shown false` (`Restart`, `SaveLoad`, `Language`, `Display`, `Volume`, `Camera`) and the Frame rate option with
`project.setPauseMenuOptionShown --option engine.frameRate --shown false`. Play, the exported game, scenarios and
captures all hide them. The **Camera** row, with its own page, shows by itself in a scene with an enabled follow camera
(distance, height, field of view, invert) or first-person camera (sensitivity, invert). `--entry Camera` hides it all;
hide one of its rows by option id: `camera.distance`, `camera.height`, `camera.fov`, `camera.invert`, `look.mouse`,
`look.stick`, `look.aimed`, `look.invert_mouse`, `look.invert_stick`. Restyle it freely; a button added to its
`Panel` gets `ui.clicked` on close (scripts pause with it).

The same menu is a title screen's **options page**: a script opens it with `ui(ctx, "PauseMenu")?.visible = true`. It
leaves out Restart, Save/Load, Replay and Quit, has Back in place of Resume, shows current values each time and does not
freeze the game. Back, Escape and gamepad B close it (`visible` is then false). Leave its entity active, and set its
`PauseMenuComponent` `opensOnPause` to false so Escape on the title does not open it.

The same goes for `INVENTORY_SCREEN` (`inventory` action, B or d-pad down: the player's `InventoryComponent`),
`CONTAINER_SCREEN` (the player uses an `open` interactable with an inventory), `SKILL_TREE` (`skills` action, K or left
stick button: the trees of `game.skills`; Assign puts an active skill in a slot, saved with the game) and the HUD's `SKILL_BAR`, one cell per slot action (`Slot:skill.slot1`).

Each pause request (Escape, Start, Android back, going to the background) also sends `game.pause_requested`
(`source`: `key`, `back`, `background`) to `ctx.events.on`, pause menu or not, for a custom pause screen.

## Other widgets

- `UIProgressBarComponent` (`value` 0..1, `direction`): health, boost, loading. A script sets `value` with
  `getComponent(ScriptUiProgressBar::class)` (Lua, TypeScript: `"UiProgressBar"`). Damage flash and low-health vignette
  are built in.
- `UISliderComponent` and `UIListComponent`: values and choices; gamepad and keyboard navigate them when focused. A script
  reads and sets a slider with `getComponent(ScriptUiSlider::class)` (Lua, TypeScript: `"UiSlider"`): `value`, `min`,
  `max`, `step`, `enabled`, `setRange(min, max)`. The player's moves arrive as `ui.value_changed`
  (`ScriptUiSliderChange`: `entity`, `value`).
- `UIImageComponent`: a texture or a tinted rectangle; 9-slice with the `slice*` insets (scalable panels).
- `UIMapComponent` with `UIMapMarkerComponent` children: a minimap around `target` (`follow`; `headingUp` turns it) or
  a fixed `minX..maxZ`. A marker moves with the object in its `follows`; `showsFacing` makes it a facing arrow.
- `TEXT_INPUT` is a one-line field (`UITextInputComponent`: `text`, `placeholderKey`, `maxLength`). With the focus it
  takes typed text and Backspace; Enter submits. Gamepad A (or a second click) opens an on-screen keyboard: d-pad
  moves, A presses a key, B closes it, Start or Done submits. `text` is the player's text, not a string key. Scripts
  read `getComponent(ScriptUiTextInput::class)?.text` (Lua, TypeScript: `"UiTextInput"`) and hear `ui.text_submitted`
  (`ScriptUiTextSubmit`: `entity`, `text`).
- A `modal` canvas takes all navigation input and traps the focus: a dialog, a title screen, any menu. The left stick
  moves the focus only in a modal canvas; over a HUD's buttons it stays the game's, and the d-pad moves the focus.
- `hiddenByModal` on a HUD or help canvas hides it while a modal canvas above it shows, so it never covers a menu.
- The focus follows the mouse, so one button at most is lit; the canvas's `pointerSelects` off keeps it until a click.
  A menu that draws its own selection listens to `ui.focus_changed`. `ui.hover_changed` (same `from`, `to`) tells what
  the pointer is over, for a help line; `to` is null once a finger is lifted.

## Worked example

A score in the top-right corner and a centred title, in English and French, in one batch (`skate batch . hud.jsonl`):

```jsonl
{"op": "text.set", "args": {"key": "hud.score", "text": "Score  %s"}}
{"op": "text.set", "args": {"key": "hud.score", "text": "Score  %s", "language": "fr"}}
{"op": "text.set", "args": {"key": "menu.title", "text": "My Game"}}
{"op": "text.set", "args": {"key": "menu.title", "text": "Mon jeu", "language": "fr"}}
{"op": "entity.createUi", "args": {"scene": "MainScene", "kind": "TEXT"}}
{"op": "entity.rename", "args": {"scene": "MainScene", "entity": "Canvas/Text", "name": "ScoreText"}}
{"op": "entity.setUiRect", "args": {"scene": "MainScene", "entity": "Canvas/ScoreText", "anchorMinX": 1, "anchorMinY": 0, "anchorMaxX": 1, "anchorMaxY": 0, "pivotX": 1, "pivotY": 0, "x": -40, "y": 30, "width": 360, "height": 56}}
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Canvas/ScoreText", "component": "UITextComponent", "fields": {"key": "hud.score", "args": ["0"], "alignX": 1.0, "fontSize": 40.0}}}
{"op": "entity.createUi", "args": {"scene": "MainScene", "kind": "TEXT"}}
{"op": "entity.rename", "args": {"scene": "MainScene", "entity": "Canvas/Text", "name": "TitleText"}}
{"op": "entity.setUiRect", "args": {"scene": "MainScene", "entity": "Canvas/TitleText", "anchorMinX": 0.5, "anchorMinY": 0.3, "anchorMaxX": 0.5, "anchorMaxY": 0.3, "pivotX": 0.5, "pivotY": 0.5, "x": 0, "y": 0, "width": 900, "height": 120}}
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Canvas/TitleText", "component": "UITextComponent", "fields": {"key": "menu.title", "alignX": 0.5, "fontSize": 96.0}}}
```

## Common mistakes

- Literal text in `key` cannot be translated: add a string key. A `%d` in it: `args` are strings, so use `%s`.
- Forgetting the canvas: an element outside any canvas is not drawn. `entity.createUi` handles it; `entity.reparent`
  out of the canvas breaks it.
- Continue that loads the slot and stays in the menu: a slot holds the data, not the scene. Load the level named
  in the data, and read the data in the level's `onCreate` (its `saves.loaded` handler does not exist yet).
- A menu with no `initialFocus` button: nothing is focused, so Enter and gamepad A do nothing until an arrow is pressed.
- Fixed pixel positions from the centre for HUD items: they drift off screen on other aspect ratios.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
