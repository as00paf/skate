# SCR-51: rigid body gravityScale and useCCD from scripts; entity.children

What changed (CrashBang CB-3: snowballs scaled gravity by hand each step; the GT parts were found by scene-wide name):

- `ScriptRigidBody.gravityScale` (read/write, Kotlin, Lua, TypeScript): multiplies the world gravity on the body
  (0 floats, 0.5 falls at half speed, negative rises). Applies at once, also on a body spawned this frame (it is kept
  on the component and handed to the body when physics builds it). NaN or infinite values are ignored. Works on a
  character body too.
- `ScriptRigidBody.useCCD` (read/write): continuous collision, so a fast, small body sweeps its path instead of
  passing through thin walls. On a body not built yet it is used when the body is built; on a live body it is applied
  at once (swept radius from its colliders, as the inspector's Use CCD does). A character body reads false and ignores
  writes.
- `ScriptEntity.children`: the entities directly under an entity, in Hierarchy order (Kotlin `List`, Lua 1-based
  table, TypeScript array).
- `docs/scripting-api.md` and the AI kit's `skate-scripting/references/script-api.md` are regenerated.

Known limit: on the Jolt backend, turning `useCCD` off on a live body keeps its swept collision until the body is
rebuilt (Bullet, the default, turns it off at once).

## Covered by headless tests (run by the agent)

- `ScriptBodyTuningTest` (engine-runtime): a real Kotlin script (`.kts`) and a Lua script each spawn a dynamic sphere,
  set `gravityScale = 0.5` and `useCCD = true`, read them back, and list `Truck`'s children (`Cab, Wheel, Bed`); the
  sphere's `RigidBody3D` ends with gravity scale 0.5 and CCD on. Also: a live backend body gets the gravity scale (NaN
  ignored), CCD on a live body calls the backend with the cube's swept radius (0.25 m) and off with 0, CCD before the
  body exists is kept on the component, a character body takes gravity scale but no CCD, `children` lists only direct
  children.
- `ScriptBodyTuningTypeScriptTest` (engine-desktop): the same scenario in TypeScript.

## Manual check in the editor (not run by the agent)

1. Open any project (e.g. a new `empty` one). In the main scene, add an empty object named `Truck` with three child
   cubes named `Cab`, `Wheel` and `Bed`.
2. Add an empty object named `Thrower` with a Script component pointing to a new file `Assets/Scripts/Throw.lua`:
   ```lua
   function onCreate(ctx)
     local floaty = ctx.scene.spawnPrimitive("sphere", {x = -2, y = 4, z = 0}, nil, "dynamic")
     floaty.getComponent("RigidBody").gravityScale = 0.1
     local normal = ctx.scene.spawnPrimitive("sphere", {x = 2, y = 4, z = 0}, nil, "dynamic")
     local body = normal.getComponent("RigidBody")
     body.useCCD = true
     ctx.log.info("ccd " .. tostring(body.useCCD))
     local names = {}
     for i, part in ipairs(ctx.scene.find("Truck").children) do names[i] = part.name end
     ctx.log.info("parts " .. table.concat(names, ","))
   end
   ```
3. Press Play. Expected: the left sphere drifts down slowly (a tenth of gravity) while the right one falls normally.
   Console: `ccd true`, then `parts Cab,Wheel,Bed`.
4. Stop Play: both spheres are gone.
