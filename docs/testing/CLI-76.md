# CLI-76: a failed batch leaves alone what other programs save in the project

1. In the engine folder run `tools/herdr/build.sh dist`; `skate` below is the `skate.bat` it prints. Use `cmd.exe`.
2. `skate create Fail --dir C:\tmp`, then `cd C:\tmp\Fail`.
3. Write `C:\tmp\fail.jsonl` with these three lines (the last one fails, after about 30 seconds):
   `{"op": "scene.create", "args": {"name": "BatchScene"}}`
   `{"op": "scene.run", "args": {"scene": "MainScene", "frames": 3000000}}`
   `{"op": "scene.entities", "args": {"scene": "Nope"}}`
4. `skate batch . C:\tmp\fail.jsonl`. While it runs, save a new file `note.txt` in `C:\tmp\Fail` from a text editor,
   and add a space at the end of `AGENTS.md`.
5. The batch ends with `Scene 'Nope' not found`. `note.txt` and your edit are still there, and `Scenes` has no
   `BatchScene.scene`.
6. Delete the last line of `fail.jsonl` and run it again: it prints a `"saved"` line, and `Scenes` has
   `BatchScene.scene`.
7. Put `{"op": "entity.create", "args": {"scene": "MainScene", "name": "Probe"}}` in place of the first line and run it
   again. While it runs, add a space at the end of `Scenes\MainScene.scene` and save. The batch ends with
   `nothing was saved, because another program also changed Scenes\MainScene.scene: run it again`, and your space is
   still there.
