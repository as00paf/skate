# CLI-27: headless `ctx.scene.restart()` works; test runs use their own save folder

Before this fix, `scene.run` (and `scene.capture`) ignored a script's `ctx.scene.restart()` (BUG-037), so "R restarts
the level" could only be checked in a window. Test runs also wrote saves (`ctx.saves.save`, the pause menu's Save) to
the player's real save folder (`%APPDATA%\<game>\Saves`).

Now:
- `scene.run` and `scene.capture`: Restart (`ctx.scene.restart()` or the pause menu's) restores the current scene as
  it was when it became current in the run, then replays the run's random values, as the exported game does
  (TLG-136). The run logs `Restarted scene <name>`; `track` reports positions in the scene the run ended on.
- `scene.run` and `scene.capture` save in a temporary folder of their own, deleted when the session ends.
- `project.play` saves in `Saves/` of its output folder (`Captures/play/...` or `--out`), emptied at the start of each
  run. A game started by hand (no automation file) still saves in the player's folder.

## Automated

`tools/herdr/build.sh test --tests "com.pafoid.skate.editor.operations.SceneRunOpTest" --tests "com.pafoid.skate.editor.operations.EnginePlayWorldRestartTest" --tests "com.pafoid.skate.engine.launcher.GameSceneRestartTest"`:
- `SceneRun_ScriptRestart_RestoresTheSceneAsItWasWhenTheRunStarted`: a real project's default scene with a Lua script
  that moves its entity and calls `ctx.scene.restart()` at x = 1; after 3 frames of 0.5 s the tracked x is below 1
  (1.5 without the restart) and the log shows `Restarted scene`.
- `SceneRun_ScriptSaves_GoToTheRunsOwnFolder`: a script's `ctx.saves.save('cli27')` writes `cli27.sksave` in the run's
  temporary folder.
- `GameSceneRestartTest` (engine-desktop; the headless run uses the game's `GameSceneRestart` since CLI-55): restart
  after a scene switch restores the switched-to scene; a second restart returns to the same point.
- `EnginePlayWorldRestartTest`: the engine's own Restart comes back after the run.
- `PlayOpsTest` / `GameAutomationTest`: `project.play` writes `savesDir` in the automation file and the game reads it.

## By hand

1. Make a project (Empty template). In its default scene add an entity `Mover` with this Lua script
   (`Assets/Scripts/Mover.lua`):
   ```lua
   function onUpdate(ctx, dt)
     local p = ctx.entity.transform.position
     p.x = p.x + dt
     if p.x >= 1 then ctx.scene.restart() end
     ctx.saves.save('cli27')
   end
   ```
   Save the scene.
2. Run `skate run <project> --frames 3 --dt 0.5 --track Mover` (or `skate op scene.run <project> --frames 3 --dt 0.5 --track Mover`).
3. Expected: the call passes and `tracked.Mover` has x below 1 (it would be 1.5 without the restart).
4. Check the player's save folder, `%APPDATA%\<project name>\Saves`: no `cli27.sksave` was written there.
5. Run `skate op project.play <project> --seconds 3 --window hidden`. Expected: `cli27.sksave` is in
   `Captures/play/<scene>-<time>/Saves/` of the project (the result's `logs` paths name that folder), not in `%APPDATA%\<project name>\Saves`.
