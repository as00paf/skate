# GUI-59: Replay screen and video export from the pause menu (REN-130j)

The pause menu of a scene that records a replay has a **Replay** row. It opens a screen that plays the recording back
with a timeline, speeds, cameras and clip marks, and exports the clip to a video. The row is missing in a scene without
a **Replay** component, and a project can hide it in *Project Settings › Game › Pause menu*.

## Controls

| Action | Keyboard | Mouse | Gamepad |
|---|---|---|---|
| Move between buttons | arrows | point | D-pad or left stick |
| Press a button | Enter | left click | A |
| Move the timeline by 0.25 s | Left / Right on the timeline | drag or click it | D-pad left / right on it |
| Back one step | Esc | the Back button | B |
| Orbit and Free cameras: look | none | hold the right button and move | right stick |
| Orbit: zoom | none | wheel | RB / LB |
| Free: fly | W A S D, Q, E, Shift | none | left stick, LT / RT |

With a gamepad, choose **Hide controls** first to zoom or to fly with the left stick.

## 1. Watch a replay

1. In the editor, create a new project from the **Skate** template (File › New Project). MainScene opens.
2. If a picture of a controller covers the bottom right of the Game view, turn it off: it is the editor's
   *Show Gamepad Overlay* in the Settings menu, not part of the game.
3. Press **Play**. Press **E** to step on the board, hold **W** for about five seconds and press **Space** once.
4. Press **Esc**. The pause menu has **Replay** under **Resume**. Move down once and press **Enter**.
5. The ride plays from its start. The HUD is hidden, and the bar at the bottom shows the time and
   **Clip 0:00.0 to …**, the whole recording.
6. Press **Enter** (Pause). Choose **Speed** and press **Enter**: 2x, then 0.25x, 0.5x and 1x.
7. Choose **Camera** and press **Enter**: Follow, Orbit, Free, then Game. In Orbit, hold the right mouse button and move
   the mouse: the camera turns around the skater.
8. Choose **HUD: hidden** and press **Enter**: the HUD appears as it was when you paused. Press **Enter** again.
9. Choose **Hide controls**: only a small reminder stays. Press **Enter**: the controls return.
10. Drag the timeline to about 1 s, choose **Start clip here**, drag to about 4 s, choose **End clip here**. The yellow
    band and the clip times follow. **Whole replay** resets them.
11. Press **Esc**: the pause menu is back with **Replay** selected. Press **Esc** again: the ride goes on from where you
    paused.

## 2. Export a video

1. Open the Replay screen again, mark a clip of about 3 s and choose **Export video**.
2. Three presets show: Share (1080p, 30 fps), Smooth (1080p, 60 fps) and Small file (720p, 30 fps). Choose **Share**.
3. The progress screen shows the percentage, with **Cancel** selected. The replay behind it advances as it is filmed.
4. **Video saved** shows the file name and the folder, `Videos\<project name>`. Choose **Show in folder**: Explorer opens
   with the file selected.
5. Play the file: it is the clip at normal speed, with its sound, without the Replay screen and without the HUD.
6. Choose **Done**, then export again with **HUD: shown**: the video has the HUD of the moment you paused.

## 3. Cancel and close

1. Start an export and press **Enter** on **Cancel**. The presets are back and `Videos\<project name>` has no new file
   and no `.part` file.
2. Start an export of a long clip with **Smooth** and close the editor before it ends. It closes normally, and there is
   again no new file. `%LOCALAPPDATA%\<project name>\Cache\VideoExport` holds no `.wav`.

## 4. French, and a scene without a replay

1. In the pause menu, choose **Language**, then **Replay**: every text is French and none is cut off.
2. Stop. Select the scene root and remove its **Replay** component. Press **Play** and **Esc**: there is no Replay row.

## Known limits

- The recording holds no UI, so an exported HUD does not change during the video.
- The game runs at about 10 frames a second while it exports. The progress and Cancel stay usable.
- Videos are `.mp4` files with the engine's FFmpeg build (REN-134), and Motion JPEG `.avi` files
  without it: about 9 MB per second at 1080p, 30 fps.
- On Android the video goes to `Movies/<project name>` as an MP4, and there is no **Show in folder** button.

## Run by the agent

A new Skate project in a real editor window:

```bash
tools/herdr/build.sh run editor --project <skate project> --play --input docs/testing/GUI-59-replay.jsonl \
  --seconds 105 --video
```

The timeline rides, opens Replay from the pause menu, exports the 6 s ride (Share), returns to the menu, changes the
language, rides on, and starts a 23 s Smooth export that the closing window interrupts. It ran twice: from English to
French and back (the choice is saved with the project). Each time, `Videos\<project>` held only the finished video
and the cache folder was empty.

| Test | Shows |
|---|---|
| `ReplayScreenSystemTest` | The whole screen with navigation input only: open, controls, export, cancel, full disk, another scene, back, and every page fits four screen shapes. |
| `ReplayVideoExportTest` | Stages, progress, saved file, cancel in every stage, a full disk, closing, leftovers deleted at the start. |
| `ReplayTransportTest`, `ReplayScreenStringsTest` | Marks, scrubbing, speeds. Every text exists in English and French and fits. |
| `MainSceneReplayTest` | The Skate project's MainScene shows the Replay row and opens the screen. |
| `OpenProjectReplayVideosTest`, `FileBrowserTest` | The editor sets the videos folder per project. The file browser command per system. |

## Not run by the agent

- A physical gamepad, and an Android device.
- **Show in folder** opening Explorer.
- A disk that really fills up: the message is tested with a simulated one.
- An exported game, macOS, Linux and the Vulkan backend.
- Listening to the exported sound.
