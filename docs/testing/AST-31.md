# AST-31: Native launcher with bundled Java (jpackage), manual test

Needs: the editor running on a JDK 17+ (it has `bin\jpackage.exe`), or `JAVA_HOME` pointing at one.

1. Run `.\gradlew.bat gameJar`, then `.\gradlew.bat run`. Open a project and set a PNG icon in **Project Settings**.
2. **File > Export Project**, target **Windows build**, mode **Release**, default output folder. The launcher step ("Building the game .exe and its Java runtime...") takes about 10 to 40 seconds.
3. Open the output folder. It holds `<Project name>.exe`, `app\` (game jar), `runtime\` (Java), `game.bin`, `manifest.json` and `game.settings.json`. There is no `run-game.bat` and no `skate-game.jar` at the top.
4. In Explorer the `.exe` shows the project icon (also in the taskbar while the game runs).
5. Start the game on a machine without Java, or simulate it in a console: `set JAVA_HOME=` and `set PATH=C:\Windows\System32;C:\Windows`, `cd /d C:\`, then run the `.exe` by its full path. `where java` finds nothing and the game still starts and loads its scene.
6. Export again in **Debug** mode. The folder also has `run-debug.bat`. Double-click it: the game runs with a console, and the console stays open if the game exits with an error.
7. Start the editor on a Java without `jpackage` (for example a JRE), then export. The export succeeds with the warning "jpackage wasn't found...", and the folder has `run-game.bat` and `skate-game.jar` (the earlier `.exe`, `app\` and `runtime\` are removed).

Automated: `.\gradlew.bat :test --tests "com.pafoid.skate.engine.utils.*"` (`IcoWriterTest`, `JPackageLauncherTest`, `ExportLauncherTest`).
