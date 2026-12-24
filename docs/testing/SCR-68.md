# SCR-68: text in the 3D world from scripts

## What changed

- `getComponent<ScriptWorldText>()` in Kotlin and `getComponent("WorldText")` in Lua and TypeScript give the World Text of
  an entity. `key`, `args`, `text` and `color` read and write.
- `text` shows only while `key` is empty, as in the Inspector. `color.w = 0` hides the text.
- No demo object in the Feature Showcase yet: its world text signs come with SMP-60, so the steps below create a label.

## Covered by tests (run by the agent)

- `ScriptWorldTextHostsTest`: a script in each language reads and sets the four fields, and gets null (nil) from an entity
  without a World Text.
- `ScriptComponentParityTest`: Lua and TypeScript have every member of the Kotlin interface.
- The scripts below were played headless on a new Feature Showcase project and
  logged the lines of step 4.
- Not run by the agent: these steps in an editor window, so the label itself was not seen.

## Manual check

1. Create a new project from the **Feature Showcase** template and add a file `Assets/Scripts/Sign.lua`:
   ```lua
   local presses = 0
   function onUpdate(ctx, dt)
     if not ctx.input.wasActionPressed("showcase.stats.strength") then return end
     presses = presses + 1
     local sign = ctx.entity.getComponent("WorldText")
     if presses % 2 == 1 then
       sign.key, sign.args = "showcase.list.row", { presses }
       sign.color = { x = 0, y = 1, z = 0 }
     else
       sign.key, sign.text = "", "Alex"
       sign.color.x = 1
     end
     ctx.log.info("lua key '" .. sign.key .. "', arg " .. sign.args[1] .. ", text " .. sign.text .. ", red " .. sign.color.x)
   end
   ```
2. Open the `FeatureShowcase` scene. Right-click the Scene viewport > **Create 3D Object** > **3D Text** (or type `3D text`
   in the search palette, Ctrl+P). Move the new "3D Text" object to where the game camera sees it when you press Play.
3. With it selected, set **Plain Text** to `Hello` in its World Text component and leave **Text Key** empty. Add a **Script** component and set its path to
   `Assets/Scripts/Sign.lua`.
4. Press Play, click the game view and press **X** four times. The label starts as a white `Hello`. It turns to a green
   `List row 1`, a yellow `Alex`, a green `List row 3` and a yellow `Alex`. The Console shows (among lines of other
   stations):
   ```text
   lua key 'showcase.list.row', arg 1, text Hello, red 0
   lua key '', arg 1, text Alex, red 1
   lua key 'showcase.list.row', arg 3, text Alex, red 0
   lua key '', arg 3, text Alex, red 1
   ```
5. Stop: the label is a white `Hello` again.
6. Add `Assets/Scripts/Sign.ts`, set the Script component's path to it and repeat step 4: the same labels, and the same
   lines starting with `ts`.
   ```typescript
   let presses = 0;
   export function onUpdate(ctx: any, dt: number) {
     if (!ctx.input.wasActionPressed("showcase.stats.strength")) return;
     presses++;
     const sign = ctx.entity.getComponent("WorldText");
     if (presses % 2 === 1) {
       sign.key = "showcase.list.row";
       sign.args = [presses];
       sign.color = { x: 0, y: 1, z: 0 };
     } else {
       sign.key = "";
       sign.text = "Alex";
       sign.color.x = 1;
     }
     ctx.log.info(`ts key '${sign.key}', arg ${sign.args[0]}, text ${sign.text}, red ${sign.color.x}`);
   }
   ```
7. Do the same with `Assets/Scripts/Sign.kts`: the lines start with `kts`.
   ```kotlin
   var presses = 0
   onUpdate { ctx, dt ->
       if (!ctx.input.wasActionPressed("showcase.stats.strength")) return@onUpdate
       presses++
       val sign = ctx.entity.getComponent<ScriptWorldText>() ?: return@onUpdate
       if (presses % 2 == 1) {
           sign.key = "showcase.list.row"
           sign.args = listOf("$presses")
           sign.color = Vector4f(0f, 1f, 0f, 1f)
       } else {
           sign.key = ""
           sign.text = "Alex"
           sign.color = sign.color.apply { x = 1f }
       }
       ctx.log.info("kts key '${sign.key}', arg ${sign.args[0]}, text ${sign.text}, red ${sign.color.x.toInt()}")
   }
   ```
