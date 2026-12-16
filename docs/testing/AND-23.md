# AND-23: an Android game runs the project's game module (`Code/`)

An Android export now carries the project's compiled `Code/` module. The export dexes the pack's
`skate/code/module.jar` into the APK asset `assets/skate/code/module.dex`. Before the first scene opens, the player
registers the module from that dex, so scene components of the module's types load. Once the scene is open, the
player installs the module's systems, options and event handlers. A TypeScript or JavaScript project script in
`Code/` stops the Android export, as one in an entity script already does.

Covered by tests the agent ran:
- `ScriptDexerTest` (the module is dexed; a `module.json` without its jar fails; no `module.json` means no module),
  `ApkAssemblerTest` (an old module dex in the template is replaced; `Code/Hud.ts` stops the export);
- `PlayerModuleTest` (`:android`, JVM): the player's module boot with the JVM loader in place of the dex one:
  register, install, close then register again, and every failure logged without crashing;
- on the Pixel 8 Pro (API 37, GL ES 3.2):
  - `ShowcaseModuleTest`: the showcase pack's module, a probe with one component and one system, registers from
    its dex, and its component decodes as a class loaded by `InMemoryDexClassLoader`;
  - `ShowcasePlayerTest`: the probe module's system runs in the played showcase. The test then fails its separate
    30 fps check (24.2 then 16.9 fps). Runs from before this change on the same phone gave 24.8 and 8.9 fps, so the
    shortfall is not from the module;
  - `ExportedApkTest`: an APK made by `ApkAssembler`, the module dex included, installs and plays.

Not run by the agent: the steps below (an editor export and a phone in your hands).

## Steps (needs a phone with USB or wireless debugging, and the Android SDK)

1. Make the project from the AST-87 steps 1 to 4 (`docs/testing/AST-87.md`): an Empty project `ModuleTest` with
   `Code/Spinner.kt` (the `Spinner` component, `SpinnerSystem` and `MyGame`), and a cube with
   `{"type": "game.Spinner", "degreesPerSecond": 120.0}` among its components.
2. Open the project in the editor. *File > Export*, target **Android (APK)**, debug signing. Export.
   - Expected: the export succeeds and writes the APK under `ModuleTest/Builds/`.
3. Install the APK on the phone (`adb install -r ModuleTest/Builds/<name>.apk`) and open the app.
   - Expected: the cube spins at about a third of a turn per second.
   - In `adb logcat -s SkateEngine`: `Game module game.MyGame registered`, and no `Game module:` error line.
4. Press back (button or gesture) to open the pause menu, choose **Quit**, then open the app again.
   - Expected: the cube spins again, and logcat shows `Game module game.MyGame registered` once more, with no
     `already registered` error.
5. Close the app. In `ModuleTest/Code/`, add `Hud.ts` with any content (for example `export {}`), then export to
   Android again.
   - Expected: the export stops with *Android games cannot run TypeScript or JavaScript scripts ...: Code/Hud.ts*.
     Delete `Hud.ts` afterwards.
