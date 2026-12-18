# SCR-55: test `ctx.leaderboards` in a headless run

What it fixes: in `scene.run` / `skate test`, a leaderboard callback never ran ("Leaderboard: loading..." forever).

Prerequisite: the headless wiring in `HeadlessPlayEngine` (docs/design/SCR-55.md, "Headless wiring") is merged.
Without it, steps 3 and 4 still show "loading...".

1. Build the CLI (`skate` on your PATH) from the branch that has SCR-55 and the CLI wiring.
2. In `../crashbang`, start the fake service with three rivals:
   `python3 Tools/fake_online.py 8765 fake.log seed`
3. In a second terminal, in `../crashbang`:
   `SKATE_ONLINE_URL=http://localhost:8765 skate run . --scene <title scene> --frames 240 --input Scenarios/board-title.jsonl`
   (the scenario opens the board from the title menu). Expected: the run's log or the board screen shows
   Ada 41250, Bjorn 47800, Chloe 58020, not "Leaderboard: loading...". `fake.log` lists
   `POST /v1/installs` and `GET /v1/games/crashbang/boards/<board>/top...`.
4. Run the same command twice: the same frames show the same rows (each answer arrives the frame after its call,
   however fast the run goes).
5. Stop the fake and run step 3 again without `SKATE_ONLINE_URL`: the board answers from the local board (empty,
   or the run's own scores), and nothing is sent to the live service (the project's `serviceUrl` is not used).

Unit proof (no window): `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.scripting.HeadlessLeaderboardsTest"`.
