# AND-4 manual test: Kotlin scripts as dex on Android, LuaJ check

Branch: `agents/scripting`. AND-4 makes the exported game's scripts run on Android:
- `ScriptDexer` (`engine-desktop/.../engine/export/android/`) runs the SDK's `d8` on each precompiled script jar of
  a pack (`skate/scripts/<key>.jar`) and writes `skate/scripts/<key>.dex`. Those files are APK assets beside
  `game.bin`; the pack itself is unchanged;
- the player registers a Kotlin host that reads the index from the pack and each script's dex from the APK, and loads
  it with `InMemoryDexClassLoader` (`DexScriptLoader`). There is no compiler on Android: a script the export did not
  precompile fails with an error naming it;
- the engine builds its Kotlin compiler host only when a script needs compiling, so the app's compiler stand-ins
  (`android/src/main/kotlin/org/jetbrains/...`) are gone;
- LuaJ: the showcase's Lua script (`ShowcasePicker.lua`) runs on the emulator through `LuaScriptHost` unchanged.

Everything below runs through the build queue, from the repository root in WSL. The builder boots the emulator; do
not start it yourself. Not covered yet: the APK export (`skate export --target android`) that adds the dex files to a
real game's APK. Here only the test APK carries them.

## A. JVM tests (no emulator)

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.export.android.*" --tests "com.pafoid.skate.engine.scripting.host.ScriptHostRegistrationTest"`
   Expected: exit 0, `tests: 13 run, 0 failures`, none skipped. `ScriptDexerTest.D8_DexesAJarOfClasses` runs the
   real `d8` from `%LOCALAPPDATA%\Android\Sdk` (it skips only on a machine without the SDK).

## B. On the emulator

2. `tools/herdr/build.sh android device --tests com.pafoid.skate.android.ShowcaseScriptsTest`
   Expected: exit 0, `tests: 1 run, 0 failures`. The job's `log.txt` shows `Showcase pack: ... KiB` and then
   `Dexed 4 scripts into ...\android\build\generated\showcasePack`. The test runs the showcase's default scene's five
   scripts for three frames: the four Kotlin ones from dex (`ShowcaseSeed`, `ShowcaseInput`, `ShowcaseVehicle`,
   `instructions`) and the Lua picker through LuaJ, with no script error.
3. `tools/herdr/build.sh android device --tests com.pafoid.skate.android.ShowcasePlayerTest`
   Expected: exit 0, `tests: 1 run, 0 failures`. The player now also waits until its own scripting system has loaded
   the four Kotlin scripts from dex. In the job's `logcat.txt`, search for `Showcase`: `scene 'FeatureShowcase',
   259 objects` and about 9,000 colours at start, as before AND-4.
4. In the same `logcat.txt`, search for `can't load this type of class file` and for `Script`.
   Expected: no match for the first (before AND-4, ART rejected the JVM classes); no script error lines.
