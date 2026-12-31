# SCR-92: scripts can tell that a destructible prop broke

1. Create a project from the **FPS Arena** template and open the `Range` scene.
2. Add `Assets/Scripts/Watch.lua` and put a Script component with it on a new empty entity:

   ```lua
   function onCreate(ctx)
     ctx.events.on("physics.fractured", function(b)
       ctx.log.info(b.target.name .. " broken by " .. (b.attacker and b.attacker.name or "nobody"))
     end)
   end
   ```

3. Press **Play** and shoot a target until it breaks. Check: the console shows one line with the target's name, broken by
   the player, and the count of broken props on the screen goes up by one.
4. Wait 4 seconds. Check: the target stands whole again, its remains are gone, and the count did not change.
5. Shoot the target again. Check: one new line, and the count goes up by one again.
6. Shoot the crate, the glass, the stone and the barrel. Check: each sends one line when it breaks, not one per piece, and
   comes back after 4 seconds.
