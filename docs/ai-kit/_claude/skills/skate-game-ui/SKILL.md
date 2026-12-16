---
name: skate-game-ui
description: "Runtime game UI: canvas, layout, widgets, focus and gamepad navigation, fonts, HUD, menus, the built-in pause menu and localization. Use for HUD, menus, strings and other in-game UI. Not for editor windows, which a game cannot change, or game rules (skate-scripting)."
---

# Skate Game UI

Game UI is entities in the scene: a **canvas** entity (`UICanvasComponent`) with UI elements below it in the
hierarchy (`UIElementComponent` plus one widget: text, image, button, slider, progress bar, list, map). It draws on
top of the game camera's view, in the exported game and in editor Play. There is no separate UI file format.

## Building UI

- `entity.createUi --kind <KIND>` creates a ready-made element: `CANVAS`, `PANEL`, `TEXT`, `IMAGE`, `BUTTON`,
  `SLIDER`, `PROGRESS_BAR`, `LIST`, `MAP`, `MAP_MARKER`. Without `--parent` it goes under the scene's first canvas
  (a canvas is created when there is none). Pass `--parent Canvas/Panel` to nest.
- New elements are named after their kind (`Canvas/Text`, `Canvas/Button`). Rename each one right after creating
  it (`entity.rename`), because scripts find UI by name and two `Text` siblings are ambiguous.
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
- `zOrder` sorts siblings, `sortOrder` sorts canvases, `opacity` fades a subtree, `visible` hides it.
- Check every screen at 16:9, 21:9 and 4:3: anchor HUD items to the corners they belong to, not to the centre.

## Text and languages

- A `UITextComponent` never holds the visible text. It holds a **key** into `Assets/strings.properties`
  (`hud.score=Score  %s`) and its translations `Assets/strings_<lang>.properties` (`strings_fr.properties`).
- `args` fill the `%s` placeholders in order. `quantity` picks a plural form: the key is then a base with
  `.one`, `.other` (and `.few`, `.many` where the language has them) variants, and the count is the first argument.
- New projects already have `Assets/strings.properties`. It is a plain text file the editor does not rewrite: add
  your keys to it with your file tools (`file.create` only makes new files, such as `strings_fr.properties`).
  A missing key draws the key itself, which is easy to spot in a check.
- `project.setLanguages --languages en,fr --startup en` sets the languages the game offers and the one it starts
  in. Offer a language only once its `strings_<lang>.properties` exists. `project.setGameLanguage --locale fr`
  switches the game's current language in `game.settings.json`, to preview a translation.
- `fontPath` takes a font asset (`Assets/Fonts/...` or `engine:Fonts/...`); `asset.setFontImport` (skate-project)
  sets its import settings.

## Making UI react

From a script (skate-scripting), a text element is a `ScriptUiText`: set its `key`, `args`, `color` and `visible`.

```kotlin
fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

onUpdate { ctx, dt ->
    text(ctx, "ScoreText")?.args = listOf(ctx.state["score"]?.toString() ?: "0")
}
```

Scripts cannot receive button clicks or move the UI focus in this engine version. Build script-driven menus out of
text elements instead: the script keeps the selected index, reads the navigation actions (`ui.up`, `ui.down`,
`ui.confirm`, `ui.cancel`, bound to arrows, Enter, Escape and the gamepad), recolours the selected entry and acts on
confirm (`ctx.scene.load` for "Play", `ctx.saves` for "Continue").

```kotlin
val ENTRIES = listOf("MenuPlay", "MenuQuit")
var selected = 0
var uiContext = -1

onCreate { ctx -> uiContext = ctx.input.pushContext("ui") }
onUpdate { ctx, dt ->
    if (ctx.input.wasActionPressed("ui.down")) selected = (selected + 1) % ENTRIES.size
    if (ctx.input.wasActionPressed("ui.up")) selected = (selected + ENTRIES.size - 1) % ENTRIES.size
    ENTRIES.forEachIndexed { i, name ->
        text(ctx, name)?.color = if (i == selected) Vector4f(1f, 0.8f, 0.2f, 1f) else Vector4f(1f, 1f, 1f, 1f)
    }
    if (ctx.input.wasActionPressed("ui.confirm") && selected == 0) {
        ctx.input.popContext(uiContext)
        ctx.scene.load("Level1")
    }
}
```

(`import org.joml.Vector4f` at the top of the script.) The script's input context is popped for you when the
script is destroyed.

## The built-in pause menu

Every game has a pause menu (Resume, Restart, Save/Load, Language, Volume, Quit), opened by the `ui.pause` action
(Escape, gamepad Start) and translated by the engine. Hide rows the game does not want with
`project.setPauseMenuEntryShown --entry SaveLoad --shown false` (`Restart`, `SaveLoad`, `Language`, `Volume`; Resume
and Quit always show). Do not build a second pause menu unless the game needs a different one.

## Other widgets

- `UIProgressBarComponent` (`value` 0..1, `direction`): health, boost, loading.
- `UISliderComponent` and `UIListComponent`: values and choices; gamepad and keyboard navigate them when focused.
- `UIImageComponent`: a texture or a tinted rectangle; 9-slice with the `slice*` insets (scalable panels).
- `UIMapComponent` with `UIMapMarkerComponent` children: a minimap that follows `target` (`follow` on) over the
  world rectangle `minX..maxX`, `minZ..maxZ`.
- A `modal` canvas takes all navigation input and traps the focus (a dialog over the game).

## Worked example

A score in the top-right corner and a centred title, in English and French. First add the strings to
`Assets/strings.properties`:

```properties
hud.score=Score  %s
menu.title=My Game
```

Then add the French strings, offer both languages and build the UI in one batch (`skate batch . hud.jsonl`):

```jsonl
{"op": "file.create", "args": {"path": "Assets/strings_fr.properties", "content": "hud.score=Score  %s\nmenu.title=Mon jeu\n"}}
{"op": "project.setLanguages", "args": {"languages": "en,fr", "startup": "en"}}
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

- Literal text in `key`: it shows as is and cannot be translated. Always add a string key.
- A `%d` placeholder: `args` are strings, so use `%s`.
- Forgetting the canvas: an element outside any canvas is not drawn. `entity.createUi` handles it; moving an element
  with `entity.reparent` out of the canvas breaks it.
- Fixed pixel positions from the centre for HUD items: they drift off screen on other aspect ratios.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
