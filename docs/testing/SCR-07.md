# SCR-07 – Scripts compile off the main thread, with a disk cache: test steps

Scene: the **Feature Showcase** scene; object `SeedLabel`, filled by `Assets/Scripts/ShowcaseSeed.kts`. No new scene content is needed: the existing seed script is the thing to watch.

1. Run `.\gradlew.bat :test --tests "com.pafoid.skate.engine.scripting.ScriptAsyncCompileTest"` → 6 tests pass (the blocking-host test shows `update` returning while the compile waits).
2. Start the editor and open a fresh project, then open the Feature Showcase scene and press Play right away → the viewport keeps drawing (no 7–13 s freeze). The seed label fills in a moment later, once the compile finishes.
3. Stop, edit `ShowcaseSeed.kts` (for example the label text), save, press Play → no freeze, and the label shows the edit.
4. Hot reload: during Play, edit and save the script → the game keeps running, and the console logs `[...ShowcaseSeed.kts] Reloaded` when the new version starts.
5. After the editor passes the project root to `ScriptingSystem` (NEEDS EDT), `<project>/.skate/cache/scripts/` holds `.jar` files. Restart the editor, then press Play in the Feature Showcase → the label fills almost at once (warm cache).
6. "Compiling scripts…" in the status bar or viewport appears once the editor reads `ScriptingSystem.isCompiling` (NEEDS EDT; key `lbl.scripting.compiling`).
