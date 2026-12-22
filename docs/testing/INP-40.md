# INP-40: players rebind controls at run time (`ctx.controls`): how to test

A script lists the actions and their bindings, waits for the next key, mouse button, gamepad button or stick push, and
binds it. The project's bindings stay the defaults; the player's changes are in `game.settings.json` (`bindings`). There
is no ready-made menu page: the steps use a small script.

## Covered by headless tests (run by the agent)

- `ScriptControlsTest`: through the real input and scripting systems with a fake keyboard and pad. A script binds an
  action to F and gamepad Y, a second run on the same settings file starts with both, and `{action:jump}` text changes at
  once. The press that is captured triggers no action until it is pressed again; Escape cancels without reaching the
  menu; it works while paused and ends with the script; conflicts and bad arguments change nothing; the same in Lua.
- `ScriptControlsTypeScriptTest`: the same calls in TypeScript.
- `BindingListenerTest`, `PlayerBindingsTest`, `BindingCodesTest`: capture and cancel rules, the player's layer over the
  project's, conflicts, kept directions, codes.
- `EngineScriptGameTest`: the engine keeps the bindings in the player's settings; Android Back only cancels a wait.
- `PackedGameSettingsTest`: an export does not ship bindings tried in editor Play.
- `ScriptControlsKotlinTest`: the script of the manual steps below, compiled and driven with a fake keyboard and pad.

## Manual (not run by the agent: the run lane cannot press keys, and there is no gamepad here)

1. Create a project from the **Marble Run** template. In its scene, add an empty object `Rebinder` with a Script
   component on a new file `Assets/Scripts/Rebinder.kts`:
   ```kotlin
   fun show(ctx: ScriptContext) =
       ctx.log.info("jump: " + ctx.controls.action("marble.jump")?.bindings?.joinToString { it.name })
   onCreate { ctx -> show(ctx) }
   onUpdate { ctx, _ ->
       if (ctx.input.isKeyPressed(75) && !ctx.controls.listening) {
           ctx.log.info("press a key or a button")
           ctx.controls.listen { pressed ->
               if (pressed != null) ctx.controls.rebind("marble.jump", pressed.code, "swap")
               show(ctx)
           }
       }
       if (ctx.input.isKeyPressed(76)) {
           ctx.controls.resetAll()
           show(ctx)
       }
   }
   ```
2. Press Play and click in the game view. The Console (Engine tab) prints `jump: Space, A`, and the controls panel in
   the game says **Space** for jump.
3. Press **K**, then **F**. The console prints `press a key or a button`, then `jump: F, A`. The controls panel says
   **F** at once, and the marble does not jump on that press. Press F again: it jumps. Space does nothing.
4. Press **K**, then **R** (restart uses it). The level does not restart. The console prints `jump: R, A`, and the
   controls panel now says **F** for restart: they swapped.
5. Press **K**, then **Escape**. The bindings are printed unchanged and the pause menu does not open. Press Escape
   again: it opens. Close it.
6. With a gamepad: press **K**, then **X** on the pad. The console prints `jump: R, X`; X does not act on that press and
   jumps on the next. Press K, then **Start**: cancelled, and the pause menu stays closed.
7. Stop Play. Window **Key Bindings** still shows Space and A for the jump. `game.settings.json` in the project folder
   has the player's `bindings`.
8. Play again: the console prints `jump: R, X` (or `R, A` without a gamepad) on start.
9. Press **L**: `jump: Space, A`, and `bindings` in `game.settings.json` is empty.
10. Export the game and run it: it starts with Space and A. Repeat step 3, quit, run it again: it starts with F.
