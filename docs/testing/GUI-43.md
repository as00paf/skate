# GUI-43: Game UI from scripts: show/hide panels, initial focus (human test)

What changed:

- Scripts reach any UI element or canvas as `UiElement` (`ScriptUiElement` in Kotlin): `visible`, `interactable`,
  `focused` (read only) and `focus()`. Hiding a panel hides everything below it; on a canvas, `visible` switches
  the whole canvas. Kotlin, Lua and TypeScript all have it.
- `UIElementComponent` has a new field, **Initial focus** (`initialFocus`). A button, slider or list with it takes
  the keyboard/gamepad focus each time it shows: at scene start, or when its panel or canvas is shown. A menu then
  opens focused, and Enter or gamepad A (`ui.confirm`) alone activates it. `focus()` from a script does the same
  on demand (it waits until the widget is shown).
- The AI kit's `components.md` now has a description for every UI component field (they come from the UI
  inspector's tooltips), and `script-api.md` lists `ScriptUiElement`.

## Steps

1. Create a new project (Empty template), open **MainScene**.
2. Create a canvas UI: Hierarchy, add UI **Panel** (it creates a **Canvas** too), rename it `Menu`. Under `Menu` add
   two **Button**s, rename them `PlayButton` and `QuitButton`, and move `QuitButton` below `PlayButton`
   (UI Element `y`: 100 and 250).
3. Select `PlayButton`: in its **UI Element** section, tick **Initial focus** (hover it: the tooltip explains it).
4. Press Play. Without touching the arrows or the mouse, `PlayButton` shows the focus outline (yellow by default).
   Press Enter (or gamepad A): the button flashes as pressed (a `ui.clicked` event fires). Press Down: the focus
   moves to `QuitButton`, and stays there (Initial focus does not take it back).
5. Stop. Add a script `Assets/Scripts/MenuToggle.kts` on the Canvas:

   ```kotlin
   onCreate { ctx ->
       ctx.events.on("ui.clicked") { click ->
           if ((click as ScriptUiClick).entity.name == "QuitButton") {
               ctx.scene.find("Menu")?.getComponent(ScriptUiElement::class)?.visible = false
           }
       }
   }
   onUpdate { ctx, _ ->
       if (ctx.input.isKeyPressed(Keys.R)) {
           ctx.scene.find("Menu")?.getComponent(ScriptUiElement::class)?.visible = true
       }
   }
   ```

   Put `import com.pafoid.skate.engine.input.Keys` on the first line of the script.
6. Press Play. Down, then Enter on `QuitButton`: the whole panel (both buttons) disappears. Press R: the panel
   shows again with `PlayButton` focused (Initial focus applies when it shows again); Enter activates it at once.
7. Untick Initial focus on `PlayButton` and add `ctx.scene.find("PlayButton")?.getComponent(ScriptUiElement::class)?.focus()`
   after the `visible = true` line. Play, hide with Quit, press R: `PlayButton` is focused again, this time by the script.
8. With a gamepad: repeat 4 and 6 with A and the d-pad.

Run by the agent: unit tests `UiInitialFocusTest` (first frame, panel shown, hide/show again, no focus steal,
`requestFocus` waiting for a hidden widget and after mouse use, reset on Play), `ScriptUiElementTest` (a Lua script
shows a hidden panel and focuses its button, then `ui.confirm` alone clicks it; Kotlin facade on buttons and canvases),
`TypeScriptUiElementTest`, and the regenerated kit/API docs (`AiKitSyncTest`, `ScriptingApiDocTest`).
Steps 1 to 8 in the running editor were not run by the agent; step 8 needs a gamepad.
