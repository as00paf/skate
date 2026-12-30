# GUI-74: hidden pause menu rows in headless runs, and the Camera page

The rows a project hides from its pause menu are now also hidden in `skate run`, `skate test` and `scene.capture`. The
whole Camera page can be hidden with one tick box. See [camera.md](../camera.md#the-pause-menus-camera-page).

## Steps

1. Create a new project from the **Racing** template. Open **Settings > Project Settings... > Game** and scroll to
   **Pause menu options**: there is a **Camera page** box, ticked.
2. Open the `Racing` scene, press Play, then Escape: the pause menu has a **Camera** row. It opens a page with distance,
   height and field of view. Stop.
3. Untick **Camera page**, press Play, then Escape: the **Camera** row is gone. Stop.
4. Tick **Save / Load** (the template hides it) and save the project. In a terminal, in the project's folder, run
   `skate op scene.capture . --scene Racing --frames 100 --input '[{"frame":60,"code":"pad.start","tap":true}]'`.
   The picture shows the pause menu with Save / Load and without Camera. Untick **Save / Load**, save, and run it again:
   Save / Load is gone too.

## Run by the agent

- `HiddenPauseRowsScenarioTest`: a new project with a follow camera. A scenario sees Restart, Save / Load and Camera;
  with `SaveLoad` hidden in `game.settings.json` the next scenario does not see Save / Load, and with `Camera` hidden it
  does not see Camera. The run does not change the file.
- `scene.capture` of a new Racing project with Start tapped, as in step 4: the picture shows Save / Load and Camera, and
  neither once both are hidden in the same session. `SceneCaptureOpGpuTest` passes.

Not run by the agent: steps 1 to 3 in the editor's window, and the `skate` command line of step 4.
