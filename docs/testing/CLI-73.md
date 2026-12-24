# CLI-73: `project.pack` leaves the test scenes out, `project.setLanguages` refuses codes that are no language

1. In the engine folder run `tools/herdr/build.sh dist`; `skate` below is the `skate.bat` it prints. Use `cmd.exe`.
2. `skate create Packs --dir C:\tmp`, `cd C:\tmp\Packs`, `skate op scene.create . --name Race`, then
   `skate op project.setSceneTest . --scene Race --test true`.
3. `skate op project.pack .`, then `findstr Race.scene Builds\manifest.json` finds nothing, as after
   `skate op project.export . --target PACK_ONLY`.
4. `skate op project.pack . --excludedScenes ""` packs it: the same `findstr` finds `Race.scene`.
   `--excludedScenes Nope` fails: `no scene 'Nope' in the project`.
5. `skate op project.setLanguages . --languages en,xx,english` fails and names `'xx', 'english'`.
   `--languages en,ja,pt-BR` succeeds, though the engine has no Japanese or Portuguese text.
