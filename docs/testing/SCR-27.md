# SCR-27: scripts receive `ui.clicked` and `ui.focus_changed` from real game UI buttons

SCR-26 added the script events `ui.clicked` (payload `{ entity }`) and `ui.focus_changed` (payload `{ from, to }`).
GUI-39 made the game UI publish `UiButtonClicked` and `UiFocusChanged` on the engine's event system. This task links
the two: during Play, every button click (mouse release over the button, or confirm with Enter or gamepad A on the
focused button) and every focus change reaches the scripts' `ctx.events.on` handlers before their next update. Outside
Play nothing is sent.

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.ScriptAnimatorUiTest"`
   Expected: exit 0, `tests: 8 run, 0 failures`.
   - `KotlinScript_ReceivesClickAndFocus_FromRealButtons` and `LuaScript_ReceivesClickAndFocus_FromRealButtons`
     build a canvas with two real buttons (`PlayButton`, `QuitButton`) and drive the real `UiInputSystem`: Tab, then
     confirm, then a mouse press and release over `QuitButton`. The script logs, in order:
     `focus none PlayButton`, `click PlayButton`, `focus PlayButton QuitButton`, `click QuitButton`.
2. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.*" --tests "com.pafoid.skate.engine.ui.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line.

## B. In the editor (not run by the agent: it needs the GUI)

1. Open any project and scene. Right-click in the scene viewport and choose **UI > Button**. The editor
   creates a `Canvas` with a `Button` inside it.
2. In the project's `assets` folder create `UiProbe.kts`:

   ```kotlin
   onCreate { ctx ->
       ctx.events.on(ScriptUiEvents.CLICKED) { e -> ctx.log.info("click ${(e as ScriptUiClick).entity.name}") }
       ctx.events.on(ScriptUiEvents.FOCUS_CHANGED) { e ->
           val f = e as ScriptUiFocusChange
           ctx.log.info("focus ${f.from?.name ?: "none"} -> ${f.to?.name ?: "none"}")
       }
   }
   ```

   Select the `Canvas`, add a Script component and pick `UiProbe.kts`.
3. Press **Play**. Click the game view, then press **Tab**. Expected: the console's Engine tab shows
   `focus none -> Button`.
4. Press **Enter**. Expected: `click Button`.
5. Move the mouse over the button, then click it. Expected: `click Button` (and a `focus` line only if the focus
   actually moved). There are no errors in the console.
6. Stop Play, then click the button in the game view. Expected: no new `click` or `focus` line.
