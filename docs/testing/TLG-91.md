# TLG-91: launcher in `engine.launcher`; the game jar packs the engine only (TLG-85 S5)

What changed: the desktop game launcher (`GameMain`, `GameLoop`, `GameView`, `GameStartup`, `GameGraphics`, `GameBin`)
moved from `com.pafoid.skate.game` to `com.pafoid.skate.engine.launcher` (`engine-desktop`). The game jars
(`build/libs/skate-game*.jar`) now hold the two engine modules and `:engine-desktop`'s runtime dependencies only: no
editor or template classes, no ImGui, no editor resources. The shader and skater-config classpath copies (`/shaders/`,
`/configs/`) now come from `:engine-runtime`'s jar instead of the editor's. `runGame` runs the built `skate-game.jar`,
the jar an export ships.

## Steps

1. Build the editor and the game jars: `.\gradlew.bat assemble` (or start the editor from IntelliJ with `PAFSK8`).
   - Expected: `build/libs/skate-game.jar` is about 10 MB smaller than before (154 MB to 144 MB on disk; see the jar diff below). Opening it in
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

`tools/scripts/verify-game-jar.sh --diff BEFORE AFTER` (it replaced `module-split.py jar-diff` in TLG-97, with the
same entry lists), before = the 2026-12-14 jar, after = the jar `runGame` built on this branch: 62,763 to 59,201
entries, 392.9 to 368.2 MB uncompressed, 154 to 144 MB on disk; 3,575 entries removed, 13 added. Its per-folder
counts give the breakdown below (`com/pafoid/skate/editor/` 2,751, `com/pafoid/skate/templates/` 43,
`com/pafoid/skate/game/` 12, `com/pafoid/skate/engine/` +13).

To repeat it: keep a copy of `build/libs/skate-game.jar` from before the change, build again, then
`tools/scripts/verify-game-jar.sh --diff <copy> build/libs/skate-game.jar`. The last four lines are the totals above.

- Removed: 2,751 `com/pafoid/skate/editor/` and 43 `com/pafoid/skate/templates/` classes, `MainKt`; ImGui (`imgui/`,
  `io/imgui/` with its native); JGit's leftover dependencies (commons-codec 249, JavaEWAH, slf4j-api); editor resources
  (`editor/help`, `editor/strings`, `editor/themes`, `templates/`, `assetstore/`, `blender/`, `mocap/`, the two editor
  icons); the 12 old `com/pafoid/skate/game/Game*` launcher classes.
- Added: the 12 `com/pafoid/skate/engine/launcher/` classes and their folder.
- Kept: all `assets/Shaders/*.glsl` under `shaders/`, the 3 `configs/`, `licenses/javamp3-LICENSE.txt`, and the
  Bullet, Jolt and LWJGL natives. The Linux and macOS jars pass the same checks (no editor, template, ImGui, JGit or
  JTS entries; every shader present).

## Run by the agent

- Unit tests: `engine.launcher.*` (the 8 moved launcher tests, among them `ExportedGameModelsTest` and
  `GameFoliageMasksTest`, which load real exported packs), `build.*` (`GameJarBuildTest`: the `gameJar` inputs, the
  libraries, `runGame` and the engine-runtime resource copies), `architecture.*`, `ProjectLifecycleEndToEndTest`,
  `JPackageLauncherTest`, `PauseMenuParityTest`.
- The jar diff above, and the jar-entry checks of `verify-game-jar.sh` on all three jars (its Gradle steps not run).
- Steps 3 and 4 through `tools/herdr/build.sh run game --bin <pack>` (`runGame` now runs `skate-game.jar`), on a
  Skate template pack and a Feature Showcase pack exported by a temporary probe test: both windows opened with the
  project name as their title, ran the whole session (25 s and 30 s) and closed, with nothing on stderr. **Not
  judged visually:** every screenshot that morning was black, the editor's too (`run editor` control shot), and so
  was the same Skate pack run from the full editor classpath, so the capture was blank, not the game. Steps 2 to 4
  in the real editor and window are left for the human.
