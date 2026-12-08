# SCR-18: detach a scatter item from a script

`getComponent("ScatterItem")` (Kotlin `getComponent<ScriptScatterItem>()`) on an entity that a prefab scatter rule
spawned (REN-68): `ruleId`, `isRecording`, `detach()`. Detaching records the item as taken, exactly like gameplay code
calling `ScatterItem.detach()`.

You need a terrain with a prefab scatter rule. Big Island's `breakableCrates` rule (TLG-20) is one. Otherwise, add a
scatter rule with a prefab (say `Crate`, with a collider) to any terrain.

1. Add an empty entity `Picker` and give it a Script component that points at a new file `Picker.lua`:
   ```lua
   function onUpdate(ctx, dt)
     if ctx.input.isKeyPressed(84) then -- T: take every crate in range and lift it 3 m
       for _, crate in ipairs(ctx.scene.findAll("Crate")) do
         local item = crate.getComponent("ScatterItem")
         if item ~= nil then
           ctx.log.info(item.ruleId .. " recording " .. tostring(item.isRecording) .. " detached " .. tostring(item.detach()))
           local p = crate.transform.position
           p.y = p.y + 3
         end
       end
     end
   end
   ```
   Use your prefab's root name in place of `Crate`.
2. Press Play and stand where crates are visible. Press T.
   - Expected: the console Engine tab shows one line per crate, such as `breakableCrates0 recording true detached true`.
     Every crate without a rigid body rises 3 m. A dynamic body stays put, because physics owns its position; move it with `teleport`.
   - Expected: in the Hierarchy the crates now sit directly under the scene, not under the terrain.
3. Press T again.
   - Expected: no new line for the crates already taken: they no longer have a ScatterItem. Only crates that streamed in since then are listed.
4. Fly far enough away that the chunk unloads (more than the detail ring, about 600 m), then come back.
   - Expected: no crate reappears at the spots the taken crates came from. The taken crates are still where they ended up.
5. Stop Play.
   - Expected: the scene is as it was before Play. Records are only written while the scene runs.

Automated: `ScriptScatterItemTest` (Kotlin, Lua and TypeScript; the record is compared with a gameplay detach).
