# SCR-85: scripts read the camera's widened field of view

`currentFov` on `ScriptFollowCamera` is the field of view the camera has now, with `speedFov` and the player's own choice
applied. Documentation: `docs/scripting-api.md`, the *Follow camera* entry.

## By hand

1. Create a **new** project from the **Racing** template. In its folder, create `Assets/Scripts/Fov.lua`:
   ```lua
   local t = 0
   function onCreate(ctx)
     local cam = ctx.entity.getComponent("FollowCamera")
     cam.speedFov = 20
     cam.speedFovAt = 20
   end
   function onUpdate(ctx, dt)
     t = t + dt
     if t < 1 then return end
     t = 0
     local cam = ctx.entity.getComponent("FollowCamera")
     ctx.log.info(cam.fov .. " now " .. cam.currentFov)
   end
   ```
2. Open the scene `Racing`. Select `Camera`, add a **Script** component and set its path to `Assets/Scripts/Fov.lua`.
3. Press **Play** and hold **W**. Check in the console, once a second: the first number stays the same, the second grows
   as the car speeds up, up to 20 more than the first (when no field of view was picked in the options).
4. Let the car stop. Check: the second number comes back down to the first.

## Run by the agent

- `ScriptChaseCameraTest`: the same script in Kotlin, Lua and TypeScript reads 60 degrees when `fov` is 50, `speedFov`
  is 10 and the target's body moves at `speedFovAt`.
- The steps above were not run in a window.
