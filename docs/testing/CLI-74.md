# CLI-74: a dry run leaves alone what other programs write in the project

1. In the engine folder run `tools/herdr/build.sh dist`; `skate` below is the `skate.bat` it prints. Use `cmd.exe`.
2. `skate create Dry --dir C:\tmp`, then `cd C:\tmp\Dry`.
3. Write `C:\tmp\calls.jsonl` with these two lines:
   `{"op": "entity.create", "args": {"scene": "MainScene", "name": "DryProbe"}}`
   `{"op": "scene.create", "args": {"name": "DryScene"}}`
4. `skate batch . C:\tmp\calls.jsonl --dry-run > out.txt`. While it runs, save a new file `note.txt` in `C:\tmp\Dry`
   from a text editor.
5. `out.txt` holds two lines and `note.txt` its text. `Scenes` has no `DryScene.scene`, and
   `findstr DryProbe Scenes\MainScene.scene` finds nothing.
6. `skate op project.pack . --dry-run` still leaves `Builds\game.bin`: a dry run keeps builds and captures.
7. `skate op project.setGameLanguage . --locale english` fails and names `'english'`; `--locale fr` succeeds.
