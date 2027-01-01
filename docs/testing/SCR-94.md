# SCR-94: a scene loaded again is as saved, and scripts can ask where a bone is

## A bone and an entity on it

1. Create a project from the **Parkour** template and open its scene.
2. In the hierarchy, add an empty entity under `Runner`, named `Tip`, with a **Bone Attachment** component and `rightHand` as its socket.
3. Add `Assets/Scripts/Where.lua` and put a Script component with it on a new empty entity at the
   top of the scene:

   ```lua
   local wait = 0
   function onUpdate(ctx, dt)
     wait = wait - dt
     if wait > 0 then return end
     wait = 1
     local hand = ctx.scene.find("Runner").getComponent("Animator").bonePosition("RIGHT_HAND")
     local tip = ctx.scene.find("Tip").transform
     if hand then ctx.log.info(string.format("hand %.2f %.2f %.2f", hand.x, hand.y, hand.z)) end
     local w, p = tip.worldPosition, tip.position
     ctx.log.info(string.format("tip %.2f %.2f %.2f, from its parent %.2f %.2f %.2f", w.x, w.y, w.z, p.x, p.y, p.z))
   end
   ```

4. Press **Play** and run around. Check: each second, `hand` and `tip` are the same place, near the runner in the
   level; the numbers after `from its parent` stay within about 2 m of zero.

## A scene entered again

1. In `CrashBang!`, remove the line `for (c in crews) c.racer.children.filter { it.name == "Rider" ...` in `onCreate` of
   `Assets/Scripts/Riders.kts`. It works around the bug.
2. Run `skate test CrashBang.skateproject Scenarios/title-looks.scenario.json` with a `skate` installed from this
   version. Check: the scenario passes (it failed with the install of 31 December, 09:02).
