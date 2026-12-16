# CLI-16: code.status shows the project scripts, scene.run fails on a script that does not load

`code.status` and `scene.run` now use the project-script API that skate-scripting added in SCR-37
(`ProjectModuleHost.status()` and `loadErrors`):

- **`code.status`** (`skate op code.status <project>`, MCP `code_status`) reports the state of `Code/`:
  - `ok`: false when the module does not build, a project script fails, or the last run had errors.
  - `module`: `loaded`, `key`, `entry`, `playing`, `lastErrors`, plus two new fields: `runErrors` (errors from
    systems and event handlers in the last run) and `failedSystems`.
  - `registered`: what the module registered.
  - `projectScripts`: one entry per `.kts`, `.lua` or `.ts` file in `Code/`, with `path`, `state` (`loaded` or
    `failed`, no longer `notLoaded`), `errors` (`path`, `line`, `column`, `message`) and `registrations`
    (`kind:key`).

  Before reporting, it reloads the project scripts that changed on disk, as the editor's file watcher does.
- **`scene.run`** fails when a project script does not load, as it already does when the module does not build. The
  message starts with "Code errors (fix Code/: …)" and lists `Code/<script>` with the script's error. A script that
  was fixed on disk loads again at the next `scene.run` or `code.status`, with no `code.build` needed.

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.editor.operations.*" --tests "com.pafoid.skate.architecture.*" --tests "com.pafoid.skate.templates.AiKitSyncTest"`
   Expected: exit 0. `CodeOpsTest`:
   - `Code/hud.lua` is listed as `loaded`, and `ok` is true;
   - `Code/broken.lua` (`error('lua nope')` in `register`) is listed as `failed`, with its error and `ok` false;
   - `scene.run` then fails, naming `Code/broken.lua` and `lua nope`;
   - once the file is fixed, `scene.run` is ok again with no `code.build`.
2. `tools/herdr/build.sh test --module tools:cli`. Expected: exit 0. `CodeBuildCliTest`:
   `skate op code.status` lists `Code/broken.lua` as `failed` with `cli nope`, and `skate op scene.run` exits 1 with
   `Code/broken.lua` and `cli nope` on stderr.
3. `tools/herdr/build.sh test --module tools:mcp`. Expected: exit 0. `KitGapsToolsTest`: the same through the
   `code_status` and `scene_run` tools (`mcp nope`; `scene_run` returns `isError`).

## B. By hand (installed `skate`, no editor)

1. Create a project: `skate create LuaDemo --dir C:\tmp`.
2. Add `C:\tmp\LuaDemo\Code\broken.lua`:
   ```lua
   function register(hooks)
     error('nope')
   end
   ```
3. `skate op code.status C:\tmp\LuaDemo`. Expected: exit code 0. The JSON shows `"ok": false` and a
   `projectScripts` entry `Code/broken.lua` with `"state": "failed"` and an error whose message contains `nope`.
4. `skate run C:\tmp\LuaDemo` (or `skate op scene.run C:\tmp\LuaDemo`). Expected: exit code 1. stderr shows
   "Code errors" and a `Code/broken.lua` line with `nope`.
5. Replace the file's content with `-- fixed`, then repeat step 3. Expected: `"ok": true` and `"state": "loaded"`.
   Step 4 now exits 0.

Part B was not run by the agent. Parts A1 to A3 were run.
