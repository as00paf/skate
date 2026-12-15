# SCR-25: script API reference generated, script errors fail `scene.run`

Slice SCR of docs/design/CLI-5.md. Three changes:

- Every script API member has a doc string (the last two missing were `ScriptScene.name` and `ScriptScene.load`).
  A test fails when a new member has none. The docs reach the editor's completion popup and the AI kit's
  `script-api.md`.
- `docs/scripting-api.md` ends with an **API reference** section, generated from the script API (`ApiIndex`) by
  `ScriptingApiDocTest`. Everything above the `<!-- Generated below ... -->` line is still hand-written; everything
  below it is rewritten when it is stale (the test then fails so the change is committed). The test also fails when
  the hand-written part names a `ctx.` member that does not exist.
- `scene.run` (and `skate run`) now runs the scene's scripts. Before, it never ran them at all. Scripts compile
  before the first frame. A script that does not compile, is missing, or throws fails the run with
  `Script errors in scene '<scene>':` and one `path:line: message` line per error (paths relative to the project).
  The CLI then exits non-zero.

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.SceneScriptsTest"`
   Expected: exit 0, `tests: 4 run, 0 failures`:
   - a Lua script runs from the first frame;
   - a script that throws on line 2 is reported once with its path and line 2, and the other script keeps running;
   - a syntax error and a missing script file are both reported;
   - nothing runs before the scene starts.
2. `tools/herdr/build.sh test --tests "com.pafoid.skate.editor.operations.SceneRunOpTest"`
   Expected: exit 0, `tests: 4 run, 0 failures`. A real project (Empty template) with a Lua script that throws makes
   `scene.run` fail with `Assets/Scripts/Boom.lua:2` and `kaboom`; a script that does not throw leaves it `Ok`.
3. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.ScriptingApiDocTest" --tests "com.pafoid.skate.templates.*"`
   Expected: exit 0. `docs/scripting-api.md` and `docs/ai-kit/` are up to date.
4. `tools/herdr/build.sh test --module tools:cli` and `--module tools:mcp`
   Expected: exit 0 (`docs/cli.md` and the MCP docs carry the new `scene.run` description).

## B. With the CLI (not run by the agent: it needs an installed `skate` CLI)

1. In an empty folder such as `C:\tmp`, create a project: `skate create RunCheck --dir C:\tmp`. The project folder
   is `C:\tmp\RunCheck` and its default scene `MainScene`.
2. `skate run C:\tmp\RunCheck --frames 30`. Expected: a JSON result (`scene`, `frames`, `wallMillis`...) and exit
   code 0 (`echo %ERRORLEVEL%` prints `0`).
3. Create `C:\tmp\RunCheck\Assets\Scripts\Boom.lua`:

   ```lua
   function onUpdate(ctx, dt)
     error("kaboom")
   end
   ```

4. Attach it to a new object of the scene:
   - `skate op entity.create C:\tmp\RunCheck --scene MainScene --name Boom`
   - `skate op component.add C:\tmp\RunCheck --scene MainScene --entity Boom --type ScriptComponent`
   - `skate op script.setPath C:\tmp\RunCheck --scene MainScene --entity Boom --path Assets/Scripts/Boom.lua`
5. `skate run C:\tmp\RunCheck --frames 30`. Expected: the run fails with `Script errors in scene 'MainScene':`
   followed by `Assets/Scripts/Boom.lua:2: ... kaboom`, and `echo %ERRORLEVEL%` is not `0`.
6. Change line 2 of `Boom.lua` to `ctx.log.info("ok")` and run again. Expected: exit code 0.
7. Open `docs/scripting-api.md`: the overview table and snippets are as before, and the **API reference** at the end
   lists `ScriptContext` first, then every other type, each member with its signature and a description.
