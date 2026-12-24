# SCR-79: scripts drive the chase camera's view

A script on a follow camera can look back (`yawOffset`), set the field of view (`fov`), widen it with speed (`speedFov`,
`speedFovAt`), look into corners (`lookAhead`, `lookAheadMax`) and limit how far the camera falls behind (`maxTrail`), in
Kotlin, Lua and TypeScript. Documentation: `docs/scripting-api.md`, section *Ragdolls, particles, follow camera and
mounts*. No template uses it yet, so these steps add a small script to a camera.

## 1. Look back and speed, in the Racing template

1. Create a **new** project from the **Racing** template. In its folder, create `Assets/Scripts/Chase.lua`:
   ```lua
   function onCreate(ctx)
     local cam = ctx.entity.getComponent("FollowCamera")
     cam.speedFov = 20
     cam.speedFovAt = 20
     cam.maxTrail = 0.5
   end
   function onUpdate(ctx, dt)
     local cam = ctx.entity.getComponent("FollowCamera")
     cam.yawOffset = ctx.input.isKeyDown(66) and 180 or 0
   end
   ```
   (66 is the B key; a real game uses an input action.)
2. Open the scene `Racing`. Select `Camera`, add a **Script** component and set its path to `Assets/Scripts/Chase.lua`.
3. Press **Play** and hold **W**. Check: the view widens smoothly as the car speeds up, and the car stays close.
4. While driving, hold **B**. Check: at once you see the front of the car and the road behind it. Release **B**: the
   camera is behind the car again, at once.
5. Press **Stop**. Check: **Field of View** on `Camera` is what it was before Play.

## 2. The player's field of view still counts, in the Skate template

1. Create a **new** project from the **Skate** template. Create `Assets/Scripts/Wide.lua` in it:
   ```lua
   function onUpdate(ctx, dt)
     ctx.entity.getComponent("FollowCamera").fov = ctx.input.isKeyDown(66) and 90 or 45
   end
   ```
2. In the scene, select the camera with the **Follow Camera** component and add a **Script** component with that path.
3. Press **Play** and hold **B**. Check: the view is much wider while B is held.
4. Press **Escape**, open **Camera** and set **Field of view** to **90**, then resume. Check: the view is wider than
   before without B, and wider still while B is held.

## Run by the agent

- `ScriptChaseCameraTest`: the same script in each language, with the real follow camera: held key, speed, a field of view
  the player picked, and Stop.
- `ChaseViewTest`: the look into a corner turns the other way while looking back.
- Not run by the agent: the steps in the editor window.
