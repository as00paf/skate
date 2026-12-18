# CLI-32: test steps (kit and CLI bugs from CB-2)

Use a copy of a game project (for example `../crashbang` copied to a temp folder) and an engine install built from
this branch. Run every command from the copy's folder; `skate` is the install's `bin/skate.bat`.

1. **ai update follows the content, not only the version.** In `.claude/skills/skate-scripting/references/script-api.md`
   replace `ScriptUiText` with `ScriptOld` and set the file's hash in `.skate-ai-kit.json` to the new text's sha256
   (or use a project whose kit was written by an older build of the same version). Run `skate ai update .`.
   Expected: the result lists the file under `written`, and the file has `ScriptUiText`, `ScriptAudioSource` and
   `ScriptMaterial` again. (With the dist install at 97aa45568 this already worked: crashbang's copy got the three
   types from `skate ai update .`; CB-2 ran an older install.)
2. **batch --dry-run writes nothing.** Write `dry.jsonl` with three lines:
   `{"op":"scene.create","args":{"name":"DryProbe"}}`,
   `{"op":"material.saveFile","args":{"file":"Assets/Materials/dry.skmat","material":{"name":"Dry","schema":"pbr-metallic-roughness","params":{},"version":2}}}`,
   `{"op":"input.editProjectActions","args":{"actions":<the whole Assets/Data/input.actions.json plus one action>}}`.
   Run `skate batch . dry.jsonl --dry-run`. Expected: every line prints its result, stderr says the dry run removed
   the new files and put back the changed ones, and `git status` shows no change (no `Scenes/DryProbe.scene`, no
   `dry.skmat`, the actions file unchanged).
3. **A failed batch writes nothing either.** Add a last line `{"op":"scene.entities","args":{"scene":"Nope"}}` and
   run `skate batch . dry.jsonl` (no dry run). Expected: exit code 1, and `git status` shows no change.
4. **input.editProjectActions after a dry run.** Remove the failing line, run the batch with `--dry-run`, then
   without. Expected: the real run prints `{"changed":true}` for `input.editProjectActions` (it printed
   `{"changed":false}` before, because the dry run had already written the file).
5. **scene.saveAs lists the scene.** `skate op scene.saveAs . --scene Title --path Scenes/Copy.scene`. Expected: the
   output has `{"saved": ...}`, and `CrashBang.skateproject`'s `scenesPath` ends with `Scenes/Copy.scene`.
6. **Relative export folder.** `skate op project.export . --target WINDOWS --outputDir RelBuild`. Expected: the export
   succeeds into `<project>/RelBuild` with `CrashBang.exe` (no `LAUNCHER_FAILED`). Windows Application Control may
   block running the unsigned exe; the export itself must succeed.
7. **No false timeline warning.** Write `Scenarios/tuckt.jsonl` with `{"t": 0, "action": "cb.tuck", "press": true}`
   and run `skate op project.play . --scene Bluebird --input Scenarios/tuckt.jsonl --seconds 3`. Expected: `warnings`
   does not hold `The input timeline names actions this game does not define: cb.tuck`. A timeline naming an action
   that does not exist (`"action": "nope"`) still gets the warning, once.
