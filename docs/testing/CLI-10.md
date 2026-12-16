# CLI-10: testing `scene.record` (CLI and MCP)

Build the tools first: `gradlew.bat :tools:cli:installDist :tools:mcp:installDist`. Run each command from the
repository root with `tools\cli\build\install\skate\bin\skate.bat` (written `skate` below). Use a scratch folder such
as `C:\tmp\rec`. `scene.record` needs a GPU and a desktop session: run it from your normal Windows session. Check
first whether ffmpeg is on your PATH: `where ffmpeg` in a `cmd` window.

1. **Make a sample.** Run `skate sample feature-showcase --dir C:\tmp\rec`. Expected: JSON naming
   `C:\tmp\rec\FeatureShowcase\FeatureShowcase.skateproject`.
2. **Record without ffmpeg.** In a `cmd` window, hide ffmpeg for this window only: `set PATH=C:\Windows\System32`.
   Run `skate op scene.record C:\tmp\rec\FeatureShowcase --seconds 3 --width 640 --height 360`. Expected: no window
   appears on screen; after a while one JSON line with `"video": null`, a `videoNote` that starts
   "mp4 needs ffmpeg on the PATH" and ends "the PNG frames were kept", `frames` with a `folder` under
   `Captures/record/FeatureShowcase-<date>-<time>/frames`, `"pattern": "frame-%05d.png"` and `"count": 91`,
   `"fps": 30`, a `sheet` path, `stats`, `errors` `[]`, and exit code 0 (`echo %ERRORLEVEL%`). The frames folder
   holds `frame-00000.png` to `frame-00090.png`, each 640 x 360. Open `sheet.png`: 12 frames of the showcase in a 4 x 3
   grid, labelled from `frame 0  0.00 s` to `frame 180  3.00 s`.
3. **Record with ffmpeg** (skip when ffmpeg is not installed; open a new `cmd` window so the PATH is whole again).
   Run the same command. Expected: `"video"` is the path of `video.mp4` in the new folder, no `videoNote`,
   `"frames": null` and no `frames` folder left on disk. Play `video.mp4`: 3 seconds of the showcase at 640 x 360.
   Add `--keepFrames true`: the mp4 and the `frames` folder are both there.
4. **Options.** `--format frames` writes the frames and the sheet and never calls ffmpeg (no `videoNote`).
   `--sheet 0` writes no sheet (`"sheet": null`). `--fps 60` renders every simulated frame (181 frames for 3 s).
   `--view 0,60,60 --pitch 45 --ui false` and `--camera <entity path>` work as on `scene.capture`.
5. **Bad options fail fast** (exit code 1, no window, nothing written): `--fps 120` fails with
   "'fps' 120 is above the simulation rate (1/dt = 60)"; `--seconds 2 --frames 10` with
   "Give 'seconds' or 'frames', not both"; `--format gif` with "'format' must be mp4 or frames".
6. **Listed as a pixel operation.** `skate ops --area scene` shows `scene.record  [file, needs display]`.
7. **MCP.** In an MCP client connected to `skate-mcp`, call `project_open` with the sample folder, then
   `scene_record` with `{"seconds": 2}`. Expected: the JSON result and one image, the contact sheet, shown in the
   client; `video` is set when the server's PATH has ffmpeg, else `videoNote` says why not.

Covered by tests: the real renderer writing a numbered 11-frame sequence at 320 x 180 and its sheet
(`SceneCaptureOpGpuTest`, `testGpu` lane); the frames, sheet, mp4, no-ffmpeg and failed-ffmpeg paths, `keepFrames`,
`format frames`, `sheet 0` and the option checks of steps 2 to 5 (`CaptureOpsTest`, on a fake render host and
encoder); ffmpeg found on the PATH, its command line and its absence (`FfmpegEncoderTest`; its real-ffmpeg encode
runs only where ffmpeg is on the PATH); step 6 and the CLI's exit code (`SceneCaptureCliTest`); step 7's image content
and no-ffmpeg note (`CaptureToolTest`). Not run by the agent: looking at the frames, the sheet and the mp4 on the
human's screen, a real ffmpeg encode if ffmpeg is not on the builder's PATH, and the MCP client display.
