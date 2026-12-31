# SCR-93: scripts can read what the character is doing

1. Create a project from the **Parkour** template and open its scene.
2. Add `Assets/Scripts/Watch.lua` and put a Script component with it on a new empty entity:

   ```lua
   function onCreate(ctx)
     for _, what in ipairs({ "traversal", "posture", "swim" }) do
       ctx.events.on("character." .. what, function(e) ctx.log.info(what .. ": " .. e.from .. " to " .. e.to) end)
     end
     ctx.events.on("character.grounded", function(e) ctx.log.info("grounded: " .. tostring(e.grounded)) end)
     ctx.events.on("character.move_refused", function(e) ctx.log.info("refused: " .. e.move .. " " .. e.reason) end)
   end
   ```

3. Press **Play** and stand still. Check: the console shows none of these lines.
4. Run into the first box. Check: `traversal: NONE to VAULT`, then `traversal: VAULT to NONE`, one line each.
5. Hold crouch, then let go. Check: `posture: STAND to CROUCH`, then `posture: CROUCH to STAND`.
6. Walk (do not run) at the red wall of the wall run and jump about 2 m before it. Check: one line,
   `refused: WALL_RUN TOO_SLOW`, for that jump. Closer, the runner may catch the edge instead.
7. Stand still 1 m from the red wall and jump. Check: one line, `refused: GRAB TOO_FAR`, for each jump.
8. Run and jump into the pool. Check: `swim: NONE to DIVE_IN`, then a line for each other way of swimming.
