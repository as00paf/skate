# SCR-43: scripts spawn prefabs and primitives, enable, disable and reparent entities

What changed (CrashBang CB-1 G1: snowballs and the endless race need entities made at run time):

- `ctx.scene.spawn(prefab, position?, parent?)` (Kotlin, Lua, TypeScript): creates a prefab in the running scene at
  once and returns its entity. `prefab` is a project prefab's asset path (`Prefabs/Snowball.prefab`, read from the
  pack in an exported game) or an engine prefab id from the editor's prefab library (`crate`, `barrel`, `bench`,
  `point_light`..., case ignored). `position` is a world position; `parent` hangs it under another entity.
- `ctx.scene.spawnPrimitive(shape, position?, parent?, body?)`: `cube`, `sphere`, `cylinder` or `plane`, with a mesh,
  a fitting collider and a `static` (default), `dynamic` or `none` body.
- Both return null and warn in the Console (`[script path] Cannot spawn ...`) for an unknown prefab or shape, a NaN
  position, or a parent that is not in the running scene. Nothing throws.
- `entity.active` (read/write): false disables the entity (systems skip it, its own scripts get `onDestroy`, and
  `onCreate` again once it is active; it and its children are not drawn). `entity.visible` only hides it.
- `entity.parent` and `entity.setParent(other, keepWorldPosition = true)`: moves it under `other` (null: the top of
  the scene), keeping its world position unless the second argument is false; false for a cycle or an entity outside
  the scene.
- `docs/scripting-api.md` and the AI kit's `skate-scripting/references/script-api.md` are regenerated.

Known limits: a spawned dynamic body exists once physics has stepped, so set its velocity from the next frame. Project
script systems (`register(hooks)`) can spawn primitives only (they get no engine spawner yet).

## Covered by headless tests (run by the agent)

- `ScriptSpawnTest` (engine-runtime): a real Kotlin script (`.kts`) and a Lua script each spawn a prefab at (1, 2, 3),
  disable it (reads back false), enable it and reparent it under `Hand` at x = 10: it ends under `Hand` at local
  (-9, 2, 3), enabled. Also: world placement under a parent, unknown prefab / NaN / foreign parent / bad shape and
  body are null with a warning, a throwing spawner is warned, every primitive has a mesh, a collider and the asked
  body, `active`/`visible` write the entity flags, `setParent` keeps the world pose under a rotated, scaled parent
  (and back to the top), keeps the local pose when asked, refuses cycles and foreign entities, and the engine
  spawner sends engine ids to the prefab library and paths to the project prefabs; a Lua script run by the real
  `ScriptingSystem` spawns through the spawner it was given.
- `ScriptSpawnTypeScriptTest` (engine-desktop): the same scenario in TypeScript, plus a dynamic cylinder spawned under the
  snowball and hidden.
- `EngineScriptSpawnTest` (engine-runtime): through the headless `Engine`'s own services, a `.prefab` file saved with
  `PrefabStore` spawns with its child and prefab marker, a missing file gives null, `crate` spawns the library's crate
  with its model, and a primitive cube's `engine:` model is resolved through the engine's AssetsManager (the test
  engine is reference-only: this module's tests cannot read the engine's model files).

## Manual check in the editor (not run by the agent)

1. Open any project (e.g. a new `empty` one). In the main scene, add a Cube named `Hand` at position (3, 1, 0).
2. Add an empty object named `Thrower` with a Script component pointing to a new file `Assets/Scripts/Spawner.lua`:
   ```lua
   local t = 0
   local box
   function onUpdate(ctx, dt)
     t = t + dt
     if t > 1 and t - dt <= 1 then
       local crate = ctx.scene.spawn("crate", {x = 0, y = 3, z = 0})
       ctx.log.info("spawned " .. crate.name)
       ctx.scene.spawnPrimitive("sphere", {x = -2, y = 4, z = 0}, nil, "dynamic")
       box = ctx.scene.spawnPrimitive("cube", {x = 3, y = 3, z = 0}, nil, "none")
       ctx.log.info("missing " .. tostring(ctx.scene.spawn("nothing")))
     elseif t > 2 and t - dt <= 2 then
       box.active = false
       ctx.log.info("box active " .. tostring(box.active))
     elseif t > 3 and t - dt <= 3 then
       box.active = true
       ctx.log.info("under hand " .. tostring(box.setParent(ctx.scene.find("Hand"))) .. " " .. box.parent.name)
     end
   end
   ```
3. Press Play. Expected:
   - At 1 s a crate appears at (0, 3, 0) and falls; a sphere appears at (-2, 4, 0) and falls; a 1 m cube appears
     floating 2 m above `Hand`. Console: `spawned Crate`, a warning `Cannot spawn 'nothing': no such prefab ...`,
     then `missing nil`.
   - At 2 s the floating cube disappears (`box active false`).
   - At 3 s it reappears at the same place (`under hand true Hand`); in the Hierarchy it is now a child of `Hand`.
4. Stop Play: the spawned crate, sphere and cube are gone (the scene is back to its pre-play state).
