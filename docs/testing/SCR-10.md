# SCR-10: `pushContext(id)` with the project's context defaults

1. Open a project, Project Settings > Input: add a context `vehicle` with priority 50 and blocking "All" (not active
   at start). Add an action `honk` in context `vehicle` bound to H.
2. Attach `Car.lua` to any entity:
   ```lua
   function onCreate(ctx) ctx.state.set("h", ctx.input.pushContext("vehicle")) end
   function onUpdate(ctx, dt)
     if ctx.input.wasActionPressed("honk") then ctx.log.info("honk") end
     if ctx.input.isKeyPressed(80) then ctx.log.info("popped " .. tostring(ctx.input.popContext(ctx.state.get("h")))) end -- P
   end
   ```
3. Press Play, press H. Expected: `honk` in the console Engine tab; other gameplay keys do nothing while it is held
   (blocking "All" from the project).
4. Press P, then H. Expected: `popped true`, and H no longer honks.

Before SCR-10 the engine gave scripts no context stack, so `pushContext` returned -1 in the editor and the game; this
change wires it too. Covered headlessly by `ScriptProjectContextsTest` (engine wiring, Kotlin, Lua, TypeScript).
