# CLI-9: testing `scene.capture` (CLI and MCP) and `--input` on `scene.run`

Build the tools first: `gradlew.bat :tools:cli:installDist :tools:mcp:installDist`. Run each command from the
repository root with `tools\cli\build\install\skate\bin\skate.bat` (written `skate` below). Use a scratch folder such
as `C:\tmp\cap`. `scene.capture` needs a GPU and a desktop session: run it from your normal Windows session.

1. **Make a sample.** Run `skate sample feature-showcase --dir C:\tmp\cap`. Expected: JSON naming
   `C:\tmp\cap\FeatureShowcase\FeatureShowcase.skateproject`.
2. **One shot.** Run `skate op scene.capture C:\tmp\cap\FeatureShowcase --frames 30 --width 1280 --height 720`.
   Expected: no window appears on screen (a hidden one is used); after a few seconds one JSON line with `shots`
   (one entry, frame 30, a path under `Captures/capture/FeatureShowcase-<date>-<time>/frame-0030.png`), `sheet` null,
   `stats` (as `skate run` prints them), `errors` `[]`, and exit code 0 (`echo %ERRORLEVEL%`). Open the PNG: the
   showcase seen from its game camera, with its game UI ("Feature showcase" title, the area list, the "How to play"
   panel), and no editor grid or gizmos. It is 1280 x 720.
3. **Several shots and the contact sheet.** Run
   `skate op scene.capture C:\tmp\cap\FeatureShowcase --at 0,60,120 --width 640 --height 360`. Expected: three shots
   and `sheet.png` in a new folder; the sheet shows the three frames side by side, labelled `frame 0  0.00 s`,
   `frame 60  1.00 s` and `frame 120  2.00 s`.
4. **Other views.** Run `skate op scene.capture C:\tmp\cap\FeatureShowcase --view 0,60,60 --pitch 45 --ui false`.
   Expected: the city seen from above at an angle, with no game UI. Then `--view 0,40,40 --lookAt "<an entity path>"`
   (take a root entity name from `skate op scene.entities C:\tmp\cap\FeatureShowcase --scene FeatureShowcase`):
   the camera faces that entity. `--camera Nope` fails at once with "Entity 'Nope' not found", no window opened.
5. **Bad options fail fast.** `--width 8` fails with "'width' must be from 16 to 7680 pixels";
   `--camera X --view 0,0,0` fails with "Give 'camera' or 'view', not both". Exit code 1, nothing written.
6. **Input timeline on `skate run`.** Write `C:\tmp\cap\moves.jsonl` with the two lines
   `{"frame": 0, "action": "Jump", "press": true}` and `{"frame": 5, "action": "NoSuchAction", "tap": true}`. Run
   `skate run C:\tmp\cap\FeatureShowcase --frames 10 --input C:\tmp\cap\moves.jsonl`. Expected: the stats JSON with
   `"unknownActions": ["NoSuchAction"]` (and `Jump` too if the project defines no `Jump` action). Change the first
   line to `{"frame": -1, "action": "Jump", "tap": true}`: the run fails with
   "Input timeline: line 1: 'frame' must be an integer >= 0". `--input` works the same on `scene.capture`.
7. **Listed as a pixel operation.** `skate ops --area scene` shows `scene.capture  [file, needs display]`.
8. **MCP.** In an MCP client connected to `skate-mcp`, call `project_open` with the sample folder, then
   `scene_capture` with `{"frames": 10}`. Expected: the JSON result and the image itself shown in the client. A
   second call with `{"at": "0,30,60"}` shows the contact sheet. The MCP server keeps running between calls (one
   hidden window for the whole session).

Covered by tests: steps 2 and 3 on the real renderer by `SceneCaptureOpGpuTest` (the Feature Showcase at 640 x 360,
frames 0 and 30, no errors, a varied frame; a new project with an unsaved UI panel at two sizes, `ui false`), the
options, output folder and attachments of steps 3 to 5 by `CaptureOpsTest`, step 6 by `SceneRunOpTest` and
`ScenePlayerTest`, step 7 by `SceneCaptureCliTest`, and step 8's image content by `CaptureToolTest` (on a fake render
host). Not run by the agent: looking at the PNGs on the human's screen, that no window flashes up in step 2, and the
MCP client display in step 8.
