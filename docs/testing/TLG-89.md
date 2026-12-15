# TLG-89: build queue run lane (editor or game in a real window, screenshots and video)

Needs a skate-builder restarted on this branch's `tools/herdr/builder.py` (the lead restarts it; an older builder
refuses `build.sh run` and asks for the restart).

1. From any worktree: `tools/herdr/build.sh run editor --seconds 20 --shot 8 --shot 20 --video`.
   - Expected: the job builds, the Skate Editor window opens on your screen, stays about 20 s, then closes by itself.
   - The result ends with `passed`, `app window: 'Skate Editor' (<w>x<h>, pid ...), ... s, closed`, two
     `screenshot: .../shot-8s.png` and `.../shot-20s.png` lines and `video: .../video.avi`.
   - Open the PNGs: they show the editor (project wizard on a fresh start), not a black frame. Open `video.avi`
     (Films & TV, Media Player or VLC): about 20 s of the editor at 8 fps.
2. Export a project (File > Export Project, pack only), then:
   `tools/herdr/build.sh run game --bin "<project>/builds/game.bin" --seconds 12 --shot 6 --video`.
   - Expected: the game window (titled with the project name) opens, runs about 12 s and closes; the result lists the
     screenshot and the video, which show the game.
3. Refusals (exit 2, nothing opens): `build.sh run`, `build.sh run game` (no `--bin`), `build.sh run editor --seconds 500`,
   `build.sh run editor --shot 30` (after `--seconds`).
4. Cancel: start step 1 with `--seconds 120`, and once the window is up run `tools/herdr/build.sh cancel <job id>` from
   another shell: the window closes and the job reports `cancelled`.

Run by the agent: steps 1 and 2 on a private builder spool (editor 1536x912 with the project wizard; a Marble Run pack
exported by a temporary probe test, HUD and level visible), and steps 3 and 4 in the offline tests
(`tools/herdr/builder.test.sh`). Step 4 was not run with a real window.
