# SCR-24: scripts read Health and restart the scene

Scripts can now read an entity's health with `getComponent("Health")` (Kotlin: `getComponent<ScriptHealth>()`). It
gives `current`, `max` and `dead`, and scripts cannot change them. They can also call `ctx.scene.restart()`, which
restarts the scene exactly as the pause menu's Restart does, once the frame is done. This works in Kotlin Script, Lua
and TypeScript. The FPS arena (TLG-59) uses both so the player can lose.

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.ScriptHealthRestartTest"`
   Expected: exit 0, `tests: 5 run, 0 failures`:
   - a Kotlin script and a Lua script read the Player's health (40 of 100, alive), then see it dead. They call
     `restart()` twice in one frame, and the game restarts once.
   - the Lua script's writes to `current` and `dead` change nothing;
   - a TypeScript script reads the same health and restarts;
   - `restart()` returns false when the game cannot restart;
   - the facade follows the component and is null on an entity without health.
2. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line.

## B. In the editor (not run by the agent: it needs the GUI)

1. Open any project with a scene that has a camera and a floor. Add an object named `Player` and give it a **Health**
   component (Inspector > Add Component). Set Max to 100 and Current to 40.
2. Add a cube a few metres above the floor with a **Rigid Body** (mass 1), so it falls in Play.
3. In the project's `assets` folder create `Lose.kts`. Key code 82 is R:

   ```kotlin
   var timer = 0f
   onUpdate { ctx, dt ->
       val health = ctx.scene.find("Player")?.getComponent<ScriptHealth>() ?: return@onUpdate
       timer += dt
       if (timer > 1f) { ctx.log.info("health ${health.current} / ${health.max} dead=${health.dead}"); timer = 0f }
       if (ctx.input.isKeyPressed(82)) ctx.log.info("restart ${ctx.scene.restart()}")
   }
   ```

   Add a Script component to any other object and pick `Lose.kts`.
4. Press **Play**. Expected: about once a second, the console's Engine tab shows `health 40.0 / 100.0 dead=false`.
5. Wait until the cube lands, click the game view, then press **R**. Expected: the console shows `restart true`.
   Play restarts as it does with the pause menu's Restart: the cube is back in the air and falls again. There are no
   errors in the console.
6. Stop Play. Expected: the scene is as it was before Play (the cube in the air, Player health 40).
