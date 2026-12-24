# SCR-68: text in the 3D world from scripts

## What changed

- `getComponent<ScriptWorldText>()` in Kotlin and `getComponent("WorldText")` in Lua and TypeScript give the World Text of
  an entity. `key`, `args`, `text` and `color` read and write.
- `text` shows only while `key` is empty, as in the Inspector. `color.w = 0` hides the text.
- Demo (SMP-70): `[World text] Script sign` in the Feature Showcase, changed by `Assets/Scripts/ShowcaseSign.lua`.

## Covered by tests (run by the agent)

- `ScriptWorldTextHostsTest`: a script in each language reads and sets the four fields, and gets null (nil) from an entity
  without a World Text.
- `ScriptComponentParityTest`: Lua and TypeScript have every member of the Kotlin interface.
- `ShowcaseSignsTest`: the sign's own script (Lua) changes key, args, text and colour.
- The scripts of the second part were played headless on a new Feature Showcase project and logged the lines of step 3.

## Manual check: the sign

1. Create a new project from the **Feature Showcase** template (an older project has no script sign) and open the
   `FeatureShowcase` scene. In the Hierarchy, open `[World text] Area` and select `[World text] Script sign`: its World
   Text has the key `showcase.worldtext.script` and shows a white `Count 0` on the upper dark board.
2. Press Play. In the area list open **Rendering** and click **World text (floor, sign, glass, outline)**. On the left,
   above `Fixed sign`, the sign changes every 2 seconds: a green `Count 1`, a yellow `2 s`, a green `Count 2`, a yellow
   `6 s`, and so on.
3. **Esc**, switch the language to French and resume: the green text reads `Compte 5` (or a later number). The yellow
   one is plain text and stays the same.
4. Stop: the sign is a white `Count 0` again.

## Optional: the same sign from each language

1. Add a file `Assets/Scripts/Sign.lua`:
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
2. Select `[World text] Script sign` and set the path of its Script component to `Assets/Scripts/Sign.lua`.
3. Press Play, open the **World text** area, click the game view and press **X** four times. The sign starts as a white
   `Count 0`. It turns to a green `List row 1`, a yellow `Alex`, a green `List row 3` and a yellow `Alex`. The Console
   shows (among lines of other stations):
   ```text
   lua key 'showcase.list.row', arg 1, text , red 0
   lua key '', arg 1, text Alex, red 1
   lua key 'showcase.list.row', arg 3, text Alex, red 0
   lua key '', arg 3, text Alex, red 1
   ```
4. Stop: the sign is a white `Count 0` again.
5. Add `Assets/Scripts/Sign.ts`, set the Script component's path to it and repeat step 3: the same labels, and the same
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
6. Do the same with `Assets/Scripts/Sign.kts`: the lines start with `kts`.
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
