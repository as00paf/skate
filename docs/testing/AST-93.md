# AST-93: Windows EXE exports warn that Smart App Control blocks them

TLG-138 found that Smart App Control (SAC) blocks every exported `.exe`. The exe is a jpackage launcher, unsigned,
with a new hash for every game and every rebuild, so it can never build the cloud reputation SAC asks for. The
human decided against paid signing for now (2026-12-17). Until exports are signed, every export that builds an `.exe`
adds the warning `EXE_UNSIGNED` (`lbl.export.warning.exe_unsigned`):

> The .exe is not signed: Smart App Control blocks it on PCs where it is on. Workaround: export with the JAR launcher
> (run-game.bat, players need Java 17+).

It appears where the other export warnings appear: in the editor's Export window, under *Warnings* in the result,
and in the `warnings` array of the CLI/MCP `export` operation (as `ExportNotice(warning=EXE_UNSIGNED, args=[])`,
like the other export warnings). There is no warning when no exe is built: the JAR launcher, the `run-game.bat`
fallback without `jpackage`, Linux, macOS, Android and pack only.

Covered headlessly by `ExportLauncherTest`:
- `Export_BuiltExeWarnsThatItIsUnsigned`: a Windows export with the EXE launcher has exactly one `EXE_UNSIGNED`.
- `Export_NoExeMeansNoUnsignedWarning`: none for the JAR launcher, the jpackage fallback, Android, Linux and pack only.

`ExportSettingsTest` checks that the key exists in English and French.

## Steps

1. Open the editor on any project and open *File > Export Project*.
2. Target *Windows*, launcher *Exe* (the default), and export. Make sure a JDK 17+ is on `JAVA_HOME`, so `jpackage`
   is found and a `.exe` is actually built.
3. Expected: the result lists, under *Warnings*, "The .exe is not signed: Smart App Control blocks it ...". The
   `.exe` is in the output folder.
4. Export again with launcher *Jar*. Expected: no "not signed" warning; the build has `run-game.bat`.
5. Optional, on a PC where SAC is on: start the `.exe` from step 2. Windows blocks it ("An Application Control policy
   has blocked this file"); `run-game.bat` from step 4 starts the game.
6. Optional, CLI: `skate export <project>` with the EXE launcher prints `EXE_UNSIGNED` in `warnings`.

Not run by the agent: steps 1 to 6 in a real editor window or CLI (the editor export flow needs clicks the run lane
cannot do); the headless tests above cover the exporter's result that both surfaces display.
