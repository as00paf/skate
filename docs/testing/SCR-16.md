# SCR-16: teleport a rigid body from a script

`getComponent("RigidBody").teleport(position, rotation?)` (Kotlin, Lua, TypeScript). The Marble Run sample (TLG-29)
uses it for respawns; until then, a quick check in any scene:

1. Add a cube entity `Marble` with a Rigid Body (mass 1) and a Box Collider, above a floor with a collider.
2. Add a Script component on `Marble` pointing at a new file `Respawn.lua`:
   ```lua
   function onUpdate(ctx, dt)
     local body = ctx.entity.getComponent("RigidBody")
     if ctx.input.isKeyPressed(32) then -- Space: throw it
       body.linearVelocity = {x = 8, y = 4, z = 0}
     end
     if ctx.input.isKeyPressed(82) then -- R: back to the start, turned 90 degrees
       ctx.log.info("teleported " .. tostring(body.teleport({x = 0, y = 3, z = 0}, {x = 0, y = 90, z = 0})))
     end
   end
   ```
3. Press Play. Press Space: the cube flies off. Press R while it is still moving.
   - Expected: the console Engine tab shows `teleported true`; the cube appears at (0, 3, 0) turned 90 degrees, stopped,
     then falls straight down onto the floor (no sideways drift, no smear from the old position).
4. Stop Play. Expected: the cube is back at its edited pose.

Covered headlessly by `ScriptTeleportTest` (real PhysicsSystem; Kotlin, Lua and TypeScript paths).
