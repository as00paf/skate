# AST-43: one-file game export (pack inside the game jar)

No scene content: this is an export option. Any project works; the steps use a new **Feature Showcase** project
because it has streamed terrain, sounds and a pause menu to check. Java 17 or newer must be installed to start the
jar (the editor's own JDK is enough). Run `gradlew gameJar` first if the export wizard says the game jar is missing.

## 1. Single jar

1. Create a new Feature Showcase project (File > New Project > Feature Showcase), then File > Export.
2. Target **Windows build**. Under it: **Launcher** *Jar*, tick **Pack data inside the game file**. Mode *Release*.
   Export.
3. Expected: the output folder (default `<project>/builds`) holds **one file**, `<project name>.jar`. No `game.bin`,
   `manifest.json`, `game.settings.json`, `CREDITS.txt`, `run-game.bat` or `.exe`.
4. Copy only that `.jar` to an empty folder (e.g. your Desktop) and double-click it (or `java -jar "<name>.jar"`).
   Expected: the game starts as it does from an exe build: the splash, then the Feature Showcase scene.
5. Walk or fly towards the streamed terrain area: the terrain chunks stream in as in an exe build (they are read
   from inside the jar).
6. Open the pause menu, change the language to French, quit. Expected: a `game.settings.json` now sits next to the
   jar. Start the jar again: the game is in French.

## 2. Exe with the pack inside

1. Same project, File > Export. **Launcher** *Exe*, **Pack data inside the game file** ticked. Export.
2. Expected: the folder holds `<name>.exe`, `app/` and `runtime/`, and no `game.bin` or `manifest.json`.
3. Run the exe. Expected: the game starts. Change the language in the pause menu and quit: `game.settings.json` is
   written next to the exe (not inside `app/`).

## 3. Switching back

1. Untick **Pack data inside the game file** and export again with *Exe*.
2. Expected: `game.bin`, `manifest.json` and `game.settings.json` are back next to the exe, and the `<name>.jar` from
   part 1 is gone (it would otherwise start with stale data).

## 4. Debug single jar (optional)

1. **Launcher** *Jar*, **Pack data inside the game file** ticked, Mode *Debug*. Export.
2. Expected: `<name>.jar`, `run-debug.bat` and `atlas_report.txt`. Double-click `run-debug.bat`: the game starts with
   a console; if it exits with an error, the console stays open.

## Notes

- With the option on and no JDK `jpackage` available, an *Exe* export writes the single jar instead and warns.
- When the project ships content that needs credits (e.g. an OpenStreetMap city), `CREDITS.txt` is inside the jar
  (`skate-pack/CREDITS.txt`, open the jar as a zip to see it), not next to it.
- The wizard remembers both choices per project.
