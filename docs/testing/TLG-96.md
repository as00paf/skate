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

Run by the agent: steps 1 and 2 on the shared builder (2026-12-15). Step 1 (job 20261215-120441-tooling-9d0c):
editor 1920x1140, project wizard visible in both shots, 182 frames in `video.avi`. Step 2 (job
20261215-124948-tooling-7fed): a Feature Showcase pack exported by the wizard (a temporary probe line in
`ProjectLifecycleEndToEndTest`, reverted), game 1920x1200 with the skater, park, sky and HUD in `shot-6s.png`,
109 frames. Step 3 and the wiring run in the offline tests (`tools/herdr/builder.test.sh`); `run-host.ps1 list` and
`session` run on the host.
