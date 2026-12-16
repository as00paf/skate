# CLI-14: code.build and code.status, game module loaded headless

The game module (`Code/**/*.kt`, TLG-93) now works from the CLI and MCP:

- **`code.build`** (`skate op code.build <project>`, MCP `code_build`) compiles `Code/` now and loads the module.
  Result: `ok`, `key`, `entry`, `errors` (`path`, `line`, `column`, `message`), `millis` (plus `cached`,
  `warnings`, `replacedComponents`). A compile error exits 1 in the CLI. Each error is printed on stderr as
  `Code/X.kt:line:column: message`. The MCP result has `isError` set. A project without `Code/` is ok, with a note.
  After a failed build, the module that was loaded stays loaded.
- **`code.status`** (`skate op code.status <project>`, MCP `code_status`) lists the loaded module (`loaded`, `key`,
  `entry`, `playing`, `lastErrors`), what it registered (components, systems, action presets, item sets,
  prediction models, options, event handlers), and the project scripts under `Code/` (`.kts`, `.lua`, `.ts`). The
  scripts are listed as `notLoaded` for now: project scripts (SCR-32) have no loader or error API yet.
- **Headless sessions load the module when the project opens** (CLI, MCP, and also `project.create`). A module that
  does not compile is logged, and its errors show in `code.status`.
- **`scene.run` fails on code errors.** It fails when the last build or load failed, with
  "Code errors (fix Code/, then code.build)" and the `path:line` lines. It also fails when a module system throws
  while the scene plays. The module's play hooks (systems, options, events) start with the run and stop after it.
  The `skate help` text for `run` says so.

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.editor.operations.*" --tests "com.pafoid.skate.architecture.*" --tests "com.pafoid.skate.templates.*" --tests "com.pafoid.skate.engine.scripting.modules.*"`
   Expected: exit 0. Among them:
   - `CodeOpsTest`:
     - a project with no code builds ok;
     - a module with a `Coin` component builds, `code.status` lists `Coin` and `Code/hud.lua`, and `scene.run` is ok;
     - a module system that throws fails `scene.run` with `Code/Game.kt:12`;
     - `Code/Broken.kt` fails the build with a line-3 error, keeps the old key, and fails `scene.run`; once it is fixed, the build and the run are ok;
     - a session reopened on the project loads `codeopsgame.CoinGame` at open.
   - `CliMcpParityGuardTest.DesignedOperations_Exist`: `code.build` and `code.status` exist in both tools.
2. `tools/herdr/build.sh test --module tools:cli`
   Expected: exit 0. `CodeBuildCliTest`: `skate op code.build` exits 1 with `Code/Broken.kt:3` on stderr. After the
   fix it exits 0 with entry `clicodegame.CliGame`, and `code.status` shows that entry and no errors.
3. `tools/herdr/build.sh test --module tools:mcp`
   Expected: exit 0. `KitGapsToolsTest.CodeTools_BuildReportsPathAndLine_StatusShowsTheModule_SceneRunFailsOnCodeErrors`.

## B. By hand (installed `skate`, no editor)

1. Create a project: `skate create CodeDemo --dir C:\tmp`.
2. Add `C:\tmp\CodeDemo\Code\Game.kt` (the error is on line 6):
   ```kotlin
   package codedemo
   import com.pafoid.skate.engine.modules.GameHooks
   import com.pafoid.skate.engine.modules.GameModule
   object Game : GameModule {
       override fun register(hooks: GameHooks) {
           val x: Int = "oops"
       }
   }
   ```
3. `skate op code.build C:\tmp\CodeDemo`. Expected: exit code 1. stderr shows
   `Code/Game.kt:6:<column>: <type mismatch message>`. The JSON on stdout has `"ok":false` and the same error.
4. `skate run C:\tmp\CodeDemo`. Expected: exit code 1 with "Code errors (fix Code/, then code.build)".
5. Change line 6 to `val x: Int = 1`, then run `skate op code.build C:\tmp\CodeDemo`. Expected: exit code 0,
   `"ok":true`, `"entry":"codedemo.Game"`, and a `millis` value.
6. `skate op code.status C:\tmp\CodeDemo`. Expected: `module.loaded` true, `entry` `codedemo.Game`, `lastErrors` [].
7. `skate run C:\tmp\CodeDemo`. Expected: exit code 0.
8. Optional (MCP): in a client connected to `skate-mcp`, call `code_build` with a broken file. Expected: the tool
   result is an error and lists `Code/Game.kt` with the line.
