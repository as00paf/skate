# CLI-72: `project.export --excludedScenes` takes scene names and refuses unknown scenes

1. In the engine folder run `tools/herdr/build.sh dist`; `skate` below is the `skate.bat` it prints. Use `cmd.exe`.
2. `skate create Leave --dir C:\tmp`, `cd C:\tmp\Leave`, then `skate op scene.create . --name Race`.
3. `skate op project.export . --target PACK_ONLY --outputDir C:\tmp\leave-out --excludedScenes Race` ends with a JSON line, and
   `findstr Race.scene C:\tmp\leave-out\manifest.json` finds nothing.
4. The same command with `--excludedScenes Race,Nope` fails: `no scene 'Nope' in the project`, followed by the project's scenes.
5. `mkdir Extra`, `copy Scenes\Race.scene Extra`, then step 3 again: it fails and lists `Extra/Race.scene` and
   `Scenes/Race.scene`. With `--excludedScenes Extra/Race.scene,Scenes/Race.scene` it exports, without both.
