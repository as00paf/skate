# SCR-86: onFixedUpdate runs at the project's physics rate

1. In any project, add `Assets/Scripts/Rate.lua` and put a Script component with it on an object of the start scene:

   ```lua
   local steps, seconds = 0, 0
   function onFixedUpdate(ctx, dt) steps = steps + 1 end
   function onUpdate(ctx, dt)
     seconds = seconds + dt
     if seconds >= 1 then
       ctx.log.info("steps " .. steps .. ", rate " .. math.floor(1 / ctx.time.fixedDeltaTime + 0.5))
       steps, seconds = 0, 0
     end
   end
   ```

2. Project Settings > Physics rate: 60 steps per second. Press Play: the console shows about `steps 60, rate 60` every
   second.
3. Stop, set the rate to 120, press Play: about `steps 120, rate 120`. With 30: about `steps 30, rate 30`.
4. Save with the rate at 120, then `skate run . --frames 120`: its log shows `rate 120` with 118 to 122 steps.
5. Export the game and start it: its log shows the same as step 4.
6. Feature Showcase, [Vehicle] Car (I, K, J, L, B): it drives, stops at a barrier and brakes as before, at 60 and at 120.

Checked by the agent: headless runs at 60 and 120 (`RunProjectSettingsTest`), a packed game at 120 loaded as the player
loads it (`PackedGameFixedUpdateTest`), the order against physics and the catch-up limit at 30, 60 and 120
(`ScriptFixedStepTest`). Not run by the agent: the exported game's window and Android.
