# INP-42: a rebind never loses a binding, whole sticks have their name, scripts add and remove bindings

## Covered by headless tests (run by the agent)

- `PlayerBindingsTest`: an input the action already has in another slot is refused with every `onConflict` but `swap`,
  and all five bindings stay; `swap` trades the two slots; a swap with another action keeps that action's slots.
- `ActionPlaceholdersTest`: `{action:...}` of a whole left stick reads "Left Stick" and "Stick gauche"; a menu direction
  still reads "Left Stick Up".
- `ScriptControlsTest`: add and remove, then a second run on the same settings file starts with them; the same calls in
  Lua. `ScriptControlsTypeScriptTest`: in TypeScript.

## Manual: scripts

1. Create a project from the **Marble Run** template. In its scene, add an empty object `Rebinder` with a Script
   component on a new file `Assets/Scripts/Rebinder.kts`:
   ```kotlin
   fun show(ctx: ScriptContext, what: String) = ctx.log.info(
       what + ": " + ctx.controls.action("marble.move_x")?.bindings?.joinToString { it.name + " " + it.scale })
   onCreate { ctx -> show(ctx, "start") }
   onUpdate { ctx, _ ->
       val c = ctx.controls
       if (ctx.input.isKeyPressed(49)) show(ctx, "share " + c.rebind("marble.move_x", "key.d", "share", 1))
       if (ctx.input.isKeyPressed(50)) show(ctx, "swap " + c.rebind("marble.move_x", "key.d", "swap", 1))
       if (ctx.input.isKeyPressed(51)) show(ctx, "add " + c.add("marble.move_x", "key.j", "reject", -1f))
       if (ctx.input.isKeyPressed(52)) show(ctx, "remove " + c.remove("marble.move_x", 0))
       if (ctx.input.isKeyPressed(53)) { c.resetAll(); show(ctx, "reset") }
   }
   ```
2. Press Play and click in the game view. The Console (Engine tab) prints `start:` and the bindings. The stick is
   **Left Stick**, not "Left Stick Right".
3. Press **1**: `share false:` and the same seven bindings (before this change, one of them was gone).
4. Press **2**: `swap true:` and the list starts with `A 1.0, D -1.0`: the two slots traded. A now rolls right.
5. Press **5**: `reset:` and the list of step 2.
6. Press **3**: `add true:` and the list ends with `J -1.0`. J rolls left. Press **3** again: `add false:`, same list.
7. Press **4**: `remove true:` and `D 1.0` is gone from the start of the list. D does nothing; the right arrow still
   rolls right.
8. Stop Play, then Play again: `start:` shows the list of step 7. Press **5** to go back to the project's bindings.

## Manual: Key Bindings window

1. In the same project, stop Play and open the **Key Bindings** window. In the Marble Run actions, find **Roll
   sideways**, click its **A** button and press **D**.
2. A dialog says the input is already used by **Roll sideways**, with **Swap** and **Cancel**. Cancel: nothing changed.
3. Do it again and click **Swap**: the two bindings traded their keys, and none is lost. Undo (**Ctrl+Z**).
