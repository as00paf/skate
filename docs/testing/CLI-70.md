# CLI-70: long arguments with the installed `skate`

1. In the engine folder run `tools/herdr/build.sh dist`; `skate` below is the `skate.bat` it prints. Use `cmd.exe`.
2. `skate create Long --dir C:\tmp`, then `cd C:\tmp\Long`. For each of 15 names: `skate op scene.create . --name <name>`.
3. `skate op project.export . --target WINDOWS --launcher JAR --outputDir C:\tmp\long-out --excludedScenes "<list>"`, where
   `<list>` is the 15 scene files' full paths (`C:\tmp\Long\Scenes\<name>.scene`), separated by commas.
4. The export ends with a JSON line, not "The syntax of the command is incorrect.", and `C:\tmp\long-out\manifest.json`
   names none of the 15 scenes.
5. `skate-mcp.bat` starts too: `bin\skate-mcp.bat < nul` ends with no error.
