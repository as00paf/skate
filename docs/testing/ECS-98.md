# ECS-98: a scene left with ctx.scene.load keeps its old state

- **Stop in the editor** already restored every scene that was open at Play, scenes entered with `ctx.scene.load`
  included. Saving is off during Play, and a save after Stop writes the edit state. A test now pins both.
- **Headless runs** (`scene.run`, `skate test`, captures, replay videos) restored only their start scene. Every scene a
  run entered is now put back before the next run.
- **`ctx.scene.load`** always enters the scene as saved, in Play, headless runs and exported games, even when it is the
  running scene. Before, Play and headless runs entered a visited scene as the game had left it. Values that must
  survive go in `ctx.saves.data`.

## Automatic tests

`VisitedScenesRunTest` (headless runs), `SceneSwitchDuringPlayTest` (Play, Stop, save), `ScriptSceneLoadTest` and
`ScriptSceneSwitchTest` (the script call, with and without a pack). `VisitedScenesCaptureGpuTest` (two captures through a
script-loaded scene) and `ReplayExportOpGpuTest` need the GPU.

## By hand (not run in a window by the agent)

1. New Project, **Empty** template. Create two scenes, `Hub` and `Level`.
2. In `Assets/Scripts`, create `Hub.lua`: `function onUpdate(ctx, dt) ctx.scene.load("Level") end`, and `Level.lua`:

   ```lua
   local steps = 0
   function onCreate(ctx) steps = 0 end
   function onUpdate(ctx, dt)
     local p = ctx.entity.transform.position
     p.x = p.x + 0.02
     steps = steps + 1
     if steps == 60 then ctx.scene.load("Hub") end
   end
   ```

3. In `Hub`, add a cube with a Script component on `Hub.lua`. In `Level`, add a cube with a Script component on
   `Level.lua`, in view of the camera. Save both scenes.
4. Select the `Hub` tab and press Play. The cube of `Level` starts from its place at every visit.
5. Press Stop. The `Hub` tab is current, neither tab is marked unsaved, and the cube of `Level` is back at its place.
