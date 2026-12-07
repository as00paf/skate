# SCR-14: script raycast hit entity and script destroy

Nothing changes in the editor on its own: this adds two script API calls. The visible use (break the crate under the
crosshair in the Big Island sample) arrives with TLG-20. Until then, a quick check in any scene with a physics object:

1. Add an entity named `Crate` with a Rigid Body (any collider), in front of the camera.
2. Add an empty entity `Breaker` with a Script component pointing at a new file `Breaker.lua`:
   ```lua
   function onUpdate(ctx, dt)
     if ctx.input.isKeyPressed(32) then -- Space
       local hit = ctx.physics.raycastHit({x = 0, y = 1, z = -10}, {x = 0, y = 1, z = 10})
       if hit ~= nil and hit.entity ~= nil then
         ctx.log.info("hit " .. hit.entity.name .. " at " .. hit.distance)
         ctx.scene.destroy(hit.entity)
       end
     end
   end
   ```
   Adjust the two ray points so the line goes through the crate.
3. Press Play, then Space.
   - Expected: the console Engine tab shows `hit Crate at <distance>`, and the crate disappears from the viewport and
     the hierarchy.
4. Stop Play.
   - Expected: the crate is back (Play restores the scene).

The same calls exist in Kotlin (`ctx.physics.raycastHit(from, to)?.entity`, `ctx.scene.destroy(entity)`) and
TypeScript. Covered headlessly by `ScriptRaycastDestroyTest` (Kotlin, Lua and TypeScript paths).
