# CLI-93: a capture runs the project's own code

Before, `scene.capture`, `scene.record` and `replay.export` loaded the components of `Code/` but ran none of its systems,
event handlers and project scripts, and did not say so. With the input of `areas/swim-take-control`, `scenario.run`
reached the swimmer, while `scene.capture` left the legend closed, went to **Fog** and took the Walker. Now they run the
same code as `scene.run`.

## Steps (Git Bash, with the `skate` CLI installed, on a desktop)

1. `skate create Shots --template feature-showcase --dir /tmp/skate-93`, then `cd /tmp/skate-93/Shots`.
2. Run:

   ```
   skate op scene.capture . --at 0,43,58 --input '[{"frame":20,"action":"ui.next","tap":true},{"frame":25,"action":"ui.next","tap":true},{"frame":30,"action":"ui.next","tap":true},{"frame":35,"action":"ui.next","tap":true},{"frame":40,"action":"ui.confirm","tap":true},{"frame":45,"action":"ui.down","tap":true},{"frame":50,"action":"ui.down","tap":true},{"frame":55,"action":"ui.confirm","tap":true}]'
   ```

   Expected: exit 0. Open the `sheet.png` it names: in the legend (top left) **Rendering** is open at frame 0, every
   section is closed at frame 43 and **World** is open at frame 58.
3. Add a line `oops` at the end of `Code/Spinner.kt` and run `skate op scene.capture . --frames 2`.
   Expected: exit 1, `Code errors`, with `Code/Spinner.kt` and the line. No image is written.

## Automated

`CaptureProjectCodeGpuTest`: a panel painted by a component and a system in `Code/`, seen by `scene.capture` and
`scene.record`; an error in that system fails the capture.
