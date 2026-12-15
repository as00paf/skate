# TLG-91: launcher in `engine.launcher`; the game jar packs the engine only (TLG-85 S5)

What changed: the desktop game launcher (`GameMain`, `GameLoop`, `GameView`, `GameStartup`, `GameGraphics`, `GameBin`)
moved from `com.pafoid.skate.game` to `com.pafoid.skate.engine.launcher` (`engine-desktop`). The game jars
(`build/libs/skate-game*.jar`) now hold the two engine modules and `:engine-desktop`'s runtime dependencies only: no
editor or template classes, no ImGui, no editor resources. The shader and skater-config classpath copies (`/shaders/`,
`/configs/`) now come from `:engine-runtime`'s jar instead of the editor's. `runGame` runs the built `skate-game.jar`,
the jar an export ships.

## Steps

1. Build the editor and the game jars: `.\gradlew.bat assemble` (or start the editor from IntelliJ with `PAFSK8`).
   - Expected: `build/libs/skate-game.jar` is about 9 MB smaller than before (see the jar diff below). Opening it in
     7-Zip shows `com/pafoid/skate/engine/launcher/GameMainKt.class`, `shaders/`, `configs/`, and no
     `com/pafoid/skate/editor/`, `com/pafoid/skate/templates/` or `imgui/` folders.
2. Open the editor on the Skate template project, scene `MainScene`. File > Export Project (desktop, pack and jar).
   - Expected: the export finishes; `<project>/builds/skate-game.jar` is the new jar.
3. Run the export: double-click `<project>/builds/<game>.exe` (or `java -jar skate-game.jar` in `builds/`).
   - Expected: the game window opens with the project name as its title and plays `MainScene`: the skater stands on
     the ground, the park is lit and shaded (shaders load from the jar), and pressing Escape opens the pause menu.
4. Same with the Feature Showcase project (exported the same way).
   - Expected: it starts and its scene renders like in the editor's Play mode.
5. `tools/scripts/verify-game-jar.sh` (WSL or Git Bash).
   - Expected: all four steps pass, including the new line `game jar has no editor, template or ImGui classes`.

## Jar diff (before/after, Windows `skate-game.jar`)

Before (62,763 entries): 2,751 `com/pafoid/skate/editor/` classes (14.5 MB uncompressed), 43 `templates/` classes,
ImGui (`imgui/`, `io/imgui/`: 7.4 MB with its native), and 1.3 MB of editor resources (`editor/`, `templates/`,
`assetstore/`, `blender/`, `mocap/`, the two editor icons). All of them leave the jar; `shaders/`, `configs/` and
`licenses/` stay (now from `:engine-runtime`). The after count is re-measured on the first `gameJar` build.

## Run by the agent

- Unit tests: `engine.launcher.*` (the 8 moved launcher tests, among them `ExportedGameModelsTest` and
  `GameFoliageMasksTest`, which load real exported packs), `build.*` (`GameJarBuildTest`: the `gameJar` inputs, the
  libraries, `runGame` and the engine-runtime resource copies), `architecture.*`, `ProjectLifecycleEndToEndTest`,
  `JPackageLauncherTest`, `PauseMenuParityTest`.
- The jar diff, on jars built by the builder.
- Step 3 through `tools/herdr/build.sh run game --bin <pack>` (`runGame` now runs `skate-game.jar`), when the builder
  has the run lane; see the DONE line.
