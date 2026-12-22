# CLI-58: `replay.export`, a replay to a video from the CLI and MCP

What changed: the operation `replay.export` (MCP tool `replay_export`) plays a scene copy offscreen, records it as a
replay and exports a range of it to an `.avi` video with sound, through the game's own exporters. It needs a GPU and
a desktop session. There is nothing to see in the editor for this task.

1. In the main checkout, run `tools/herdr/build.sh dist` and open a terminal where `skate` is that install
   (`bin/skate`, see docs/cli.md).
2. Make a project: `skate sample --dir <folder>`. It prints the project folder, here `<project>`.
3. `skate op replay.export <project> --seconds 6 --from 1 --to 5 --out Videos/take.avi`. Expected: progress lines
   (`Replay export, play: 10 % ...`, then `sound`, then `video`), then one JSON line with `"video":"Videos/take.avi"`,
   `"width":1920`, `"height":1080`, `"fps":30`, `"frames":120`, `"seconds":4.0`.
4. Open `<project>/Videos/take.avi` in VLC. Expected: 4 seconds of the showcase from the game camera, with no HUD.
5. The same command with `--preset small --ui true --out Videos/hud`. Expected: `Videos/hud.avi`, 1280 x 720, with
   the game's HUD.
6. With `--scenario Scenarios/<a scenario of the project>` instead of `--seconds`, `--from` and `--to`: the video shows
   the scenario's input played.
7. Errors, each exits with code 1 and one clear line: no `--out`; `--out x.mp4` ("must be an .avi file"); `--from 5
   --to 2`; `--seconds 200` ("At most 180 s in one video").

## Limits

- The output file must be named: the default `Videos/<Game>/` folder comes with AST-107. MP4 comes with REN-134.
- WAV clips are silent in the video: the replay voice player streams ogg and mp3 only. Each one gives a warning in the
  result (`Cannot play '...wav'`). This is an engine audio limit that a replay in the game has too.
- Time while the game is paused is not recorded, and a restart starts a new recording: the result warns when the
  recording is shorter than asked.
- Not run by the agent: playback in a video player (the test decodes the file's frames and sound instead).
