# AST-87: the desktop export packs the game module (`Code/`) and project scripts

An export now compiles the project's `Code/**/*.kt` (a cache hit when nothing changed since the editor last compiled
it) and writes the module into the pack as `skate/code/module.jar` plus `skate/code/module.json`. The `.kt` sources
are not shipped. When `Code/` does not compile, the export stops and lists every error as `path:line:column: message`.
Project scripts in `Code/` (`.kts`, `.lua`, `.ts`) are packed and cooked like entity scripts.
The exported game registers the module before its first scene loads, so module components in scenes work, and
installs it (systems, options, event handlers) once the scene is open.

Covered headlessly by `GameModuleExportTest` (a real export: module and project scripts in the pack, the game's
registration from the pack, the compile error with file and line, a project without `Code/`) and
`PackedGameModuleTest` (the `module.json` format and its schema checks).

Until EDT-197 lands, the editor has no *New > Code file* and no inspector for module components, so these steps
create the files by hand.

## Steps

1. Create a new project from the **Empty** template, for example `ModuleTest`. Close the editor.
2. In `<project>/Code/`, create `Spinner.kt` with:

   ```kotlin
   package game

   import com.pafoid.skate.engine.core.Engine
   import com.pafoid.skate.engine.ecs.components.Component
   import com.pafoid.skate.engine.ecs.components.Transform
   import com.pafoid.skate.engine.ecs.systems.System
   import com.pafoid.skate.engine.getComponent
   import com.pafoid.skate.engine.modules.EngineHooks
   import com.pafoid.skate.engine.modules.GameHooks
   import com.pafoid.skate.engine.modules.GameModule
   import com.pafoid.skate.engine.modules.component
   import kotlinx.serialization.Serializable

   @Serializable
   class Spinner(var degreesPerSecond: Float = 90f) : Component()

   class SpinnerSystem : System() {
       private val spinners = query(Spinner::class, Transform::class)
       override fun update(dt: Float) {
           spinners.forEach { go ->
               val t = go.getComponent<Transform>() ?: return@forEach
               t.rotation.y += go.components.filterIsInstance<Spinner>().first().degreesPerSecond * dt
           }
       }
   }

   object MyGame : GameModule {
       override fun register(hooks: GameHooks) = hooks.component { Spinner() }
       override fun install(engine: Engine, hooks: EngineHooks) = hooks.system(SpinnerSystem())
   }
   ```

3. Open the project and add a cube to the scene (right-click the viewport > *Create 3D Object > Cube*). Save, then close the editor.
4. In `<project>/Scenes/<scene>.scene`, find the cube's `"components"` list and add this entry after its last
   component (mind the comma before it). Save the file.

   ```json
   {"type": "game.Spinner", "degreesPerSecond": 120.0}
   ```

5. Open the project again and export it for Windows (*File > Export Project*, default options).
   - Expected: the export succeeds. The console has a line `Game module game.MyGame compiled in … ms` (or
     `from the cache`).
6. Run the exported game (`<project>/Builds/<name>.exe` or `run-game.bat`).
   - Expected: the cube spins about its vertical axis. The game log (`Debug` build: the console) shows
     `Game module game.MyGame registered`.
7. Close the game. In `Code/Spinner.kt`, change `90f` to `"ninety"` and save.
8. Export again.
   - Expected: the export fails with *The game code in Code/ doesn't compile, so the game wasn't exported.* and a
     detail line naming `Code/Spinner.kt:15:…` (the `Spinner` line) and the type mismatch.
9. Optional: delete the `Code/` folder and export again.
   - Expected: the export succeeds; the game starts and the cube does not spin (its `game.Spinner` component is
     kept as a missing type and does nothing).

## Not run by the agent

Steps 3, 5–9 need the editor GUI and the exported game window. The agent checked the export and the game's
registration headlessly (`GameModuleExportTest`). It also exported a probe project like this one (Empty template, a
cube with a `game.Spinner` of 120 degrees/s, the module above with stdout prints) and ran its `game.bin` in the
game window through the build queue (`build.sh run game --bin …`, 2026-12-15): the game printed `register`,
then `install`, then the system turning `SpinningCube` from 0 to over 1300 degrees in 10 s. No screenshot was taken:
the app-side capture (REN-103) is not on master yet, so the spin itself was not seen by eye.
