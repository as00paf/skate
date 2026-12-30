# CLI-96: input events inline in a batch file

Needs a display. In a folder with a Skate project (`skate create Demo` makes one):

1. `skate op scene.create . --name Bluebird`
2. Save this line as `capture.jsonl`:

   ```
   {"op":"scene.capture","args":{"scene":"Bluebird","input":[{"frame":10,"action":"cb.steer","value":1}]}}
   ```
3. `skate batch . capture.jsonl`
   Expected: the result names one PNG. `cb.steer` is under `unknownActions`, since the project has no such action.
   Before, the line failed with "'input' must be a string".

The array also works for `input` in `scene.record`, `scene.run`, `editor.play`, `editor.shot`, `project.play` and
`replay.export`, and for `entity` and `points` in `scene.array`, `scene.dropToSurface` and `scene.alignAlongPath`. On the
command line the array is one quoted option value.
