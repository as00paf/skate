# CLI-11: testing `project.play` (CLI and MCP)

Build the tools and the game jar first: `gradlew.bat gameJar :tools:cli:installDist :tools:mcp:installDist`. Run
each command from the repository root with `tools\cli\build\install\skate\bin\skate.bat` (written `skate` below).
Use a scratch folder such as `C:\tmp\play`. `project.play` opens a real game window: run it from your normal Windows
session. A game window appears on screen and closes by itself.

**Until the player reads the automation file** (the TLG request filed with this task), steps 3 and 6 show the old
player's behaviour, which is described under each step. Steps 1, 2, 4, 5, 7 and 8 work with today's player.

1. **Make a sample.** `skate sample feature-showcase --dir C:\tmp\play`. Expected: JSON naming
   `C:\tmp\play\FeatureShowcase\FeatureShowcase.skateproject`.
2. **Play with screenshots.** `skate op project.play C:\tmp\play\FeatureShowcase --seconds 10 --shotEvery 2`.
   Expected: an export runs into `FeatureShowcase\.skate\play\build`, the game window opens and plays the showcase,
   and the window closes after about 10 s (today's player: about 15 s, when the tool stops it). One JSON line:
   `"exit": "ok"`, `"exitCode"` 0 (today's player: `null`), `"crash": null`, five `shots` (t 2, 4, 6, 8, 10) under
   `Captures/play/<scene>-<date>-<time>/`, a `sheet` path, `logs` with `stdout` and `stderr`, and exit code 0
   (`echo %ERRORLEVEL%`) unless the game logged an error. Open `sheet.png`: the five screenshots in a grid, labelled
   `2 s` to `10 s`. Today's player also adds a warning that starts "This game build does not read automation
   files", and `"automationRead": false`.
3. **Input and window.** Write `C:\tmp\play\jump.jsonl` holding one line `{"t": 2, "action": "Jump", "tap": true}`
   (use an action of the project, see Project Settings > Input). Run
   `skate op project.play C:\tmp\play\FeatureShowcase --seconds 6 --input C:\tmp\play\jump.jsonl --width 800 --height 450 --window hidden --shotAt 2.2`.
   Expected with the new player: no window on screen, the shot (800 x 450) taken just after the jump,
   `"automationRead": true`, `fps` with `avg` and `low1`, and `logs.log` set. Today's player: a visible window at the
   project's size, and the warning lists the timeline and the window options as not applied.
4. **Record.** `skate op project.play C:\tmp\play\FeatureShowcase --seconds 8 --record true`. With ffmpeg on the
   PATH: `"video"` points at `video.mp4` (8 s at 30 fps, no audio) and the frames are gone. Without ffmpeg
   (`set PATH=C:\Windows\System32` in that `cmd` window first): `"video": null`, a `videoNote` that starts
   "mp4 needs ffmpeg" and ends "the JPEG frames were kept", and `videoFrames` with the folder and count. In both
   cases `sheet.png` shows 12 frames of the session.
5. **Crash.** Export a build, then play a broken one: `skate op project.export C:\tmp\play\FeatureShowcase --target WINDOWS --launcher JAR --outputDir C:\tmp\play\build`,
   then delete `C:\tmp\play\build\game.bin` and run `skate op project.play C:\tmp\play\FeatureShowcase --build C:\tmp\play\build --seconds 5`.
   Expected: no window stays open, `"exit"` is `crash` or the error "Game data (game.bin) not found" is listed under
   `errors`, and the exit code is 1.
6. **Hang.** With the new player only: a game that does not quit after `--seconds` plus 30 s is killed and the result
   says `"exit": "timeout"` with exit code 1. (Not reproducible on purpose with a normal game; covered by tests.)
7. **Bad options fail fast** (exit code 1, no export, no window): `--seconds 700` ("at most 600"), `--window tiny`
   ("visible or hidden"), `--width 640` alone ("together"), `--record true --fps 60` ("'fps' must be from 1 to 30"),
   `--input "[{\"frame\": 3, \"action\": \"Jump\", \"tap\": true}]"` ("'t' (seconds), not 'frame'").
8. **Listed and in MCP.** `skate ops --area project` shows `project.play  [file, needs display]`. In an MCP client
   connected to `skate-mcp`, call `project_open` with the sample folder, then `project_play` with
   `{"seconds": 6, "shotEvery": 2}`: the JSON result and one image, the contact sheet.

Covered by tests: the automation file, the capture variables and shot names, log, stderr and crash reading, the frame
rate, shot times, the constant-rate sequence and build lookup (`PlayAutomationTest`); the operation on a fake game
(ok, shots and sheet, crash with its stack, timeout, a build that ignores automation, record with and without
ffmpeg, option checks; `PlayOpsTest`); a real child JVM for exit codes, the environment, a crash on stderr, the
timeout kill and the acknowledgement timing, and the sheet from PNG and JPEG (`ProcessGamePlayerTest`); the CLI's
exit code and input file (`ProjectPlayCliTest`); MCP image content and the error flag (`PlayToolTest`). Not run by
the agent: every step above in a real window (the export, the game window, looking at shots, sheet and mp4), and the
MCP client display.
