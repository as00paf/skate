# SCR-78: ctx.weapons.detonate()

A script sets off the remote charges (C4) of its own entity with `ctx.weapons.detonate()`, in Kotlin, Lua and TypeScript.
Documentation: `docs/scripting-api.md`, section *Currency, shops, achievements and weapons*. No template uses it yet, so
these steps add a small script to the player.

## Steps

1. Create a **new** project from the **FPS arena** template. In its folder, create `Assets/Scripts/Timer.lua`:
   ```lua
   local left = 0
   function onCreate(ctx)
     ctx.weapons.onFired(function(weapon) if weapon == "c4" then left = 3 end end)
   end
   function onUpdate(ctx, dt)
     if left > 0 then
       left = left - dt
       if left <= 0 then ctx.weapons.detonate() end
     end
   end
   ```
2. Open the scene `Arena` and delete every `Enemy_*` object under the scene's root. Select `Player`, add a **Script**
   component and set its path to `Assets/Scripts/Timer.lua`.
3. Press **Play**, turn round and walk over the coloured boxes along the wall behind you to pick up the weapons.
4. Press **4** until the name at the bottom right is the C4's. Throw one at a wall, then press **2** at once to take the
   pistol. Do not press the right mouse button. Check: the C4 is gone 3 seconds after the throw, and your view shakes when
   you are near. There is no fireball.
5. Throw two within 3 seconds. Check: both go off together, 3 seconds after the second throw.

## Run by the agent

- `ScriptDetonateTest`: the same script in each language throws a C4 at a wall; it waits there, and goes off when the
  script calls `detonate()`.
- The script above on the player of a generated FPS arena project, headless: the C4 goes off 3 seconds after the throw
  with the rocket launcher in hand.
- Not run by the agent: the steps in the editor window.
