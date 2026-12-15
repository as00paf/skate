# TLG-96: run lane screenshots show the rendered frame, not black

The run lane no longer grabs the window from outside (PrintWindow came back black for every GL window on this host).
The app captures its own back buffer (REN-103's `RunCapture`): `builder.py run-session` sets `SKATE_RUN_CAPTURE_DIR`
(the job directory), `SKATE_RUN_CAPTURE_SHOTS` (the `--shot` times) and `SKATE_RUN_CAPTURE_FPS` (8 with `--video`),
and packs the app's `frames/frame-<ms>.jpg` into `video.avi`. `run-host.ps1 session` only times the session and
closes the window.

Needs a skate-builder restarted on this branch's `tools/herdr/builder.py` and `run-host.ps1` (the lead restarts it).

1. `tools/herdr/build.sh run editor --seconds 20 --shot 8 --shot 20 --video`
   - Expected: `passed`, `app window: 'Skate Editor' (<w>x<h>, pid ...), ... s, closed`, two `screenshot:` lines
     without `(ALL BLACK)`, and `video: .../video.avi`.
   - Open `shot-8s.png` and `shot-20s.png`: the editor (project wizard on a fresh start), not black. `video.avi`
     plays about 20 s of the editor at up to 8 fps; the job directory holds no `frames/` folder.
2. Export a project (File > Export Project, pack only), then
   `tools/herdr/build.sh run game --bin "<project>/builds/game.bin" --seconds 12 --shot 6 --video`.
   - Expected: `passed`; the screenshot and the video show the game.
3. Guard: a run whose every screenshot is black fails with `every screenshot is all black ... the job fails`; a run
   where the app wrote no screenshot fails with `the app wrote no screenshot at ... s`.

Run by the agent: step 3 and the wiring of steps 1 and 2 in the offline tests (`tools/herdr/builder.test.sh`: the
capture variables and `WSLENV` reach the app, its shots are judged black or not, its JPEG frames become `video.avi`,
missing shots fail the job); `run-host.ps1 list` and `session` run on the host through PowerShell. Not run by the
agent yet: steps 1 and 2 with a real window (they need the builder restarted on this branch).
