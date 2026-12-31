# SCR-91: scripts swap an entity's model and material

1. Create a project from the **Feature Showcase** template and open the `FeatureShowcase` scene. Right-click in the
   viewport, in front of the start point, and choose **Create 3D Object > Cube**.
2. Add `Assets/Scripts/Swap.lua` and put a Script component with it on the cube:

   ```lua
   local models = { "engine:Models/sphere.obj", "engine:Models/bench.obj", "engine:Models/cube.obj" }
   local shown = 0
   function onUpdate(ctx, dt)
     local step = math.floor(ctx.time.elapsed / 2)
     if step == shown then return end
     shown = step
     local r = ctx.entity.getComponent("Renderer")
     r.setModel(models[step % 3 + 1])
     r.setMaterial(step % 2 == 0 and "engine:Materials/rock.skmat" or nil)
   end
   ```

3. Press **Play**. Check: every 2 seconds the object changes model, and its material changes in the same frame between
   rock and the model's own. The game does not freeze at a change.
4. Stop, replace `engine:Models/bench.obj` with `Assets/Models/none.obj` and press **Play** again. Check: the console
   shows one error with the cube's name and `Assets/Models/none.obj`, and the object keeps the model it had.
5. Undo that change, save, export the project and start the game. Check: the object changes as in step 3.
