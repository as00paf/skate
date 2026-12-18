# PHY-73: testing Jolt with Smart App Control on

Leave Smart App Control as it is (On).

1. Build the editor (or pull master after the merge). The first start extracts
   `%APPDATA%\Skate\natives\joltjni-5eaf295f3504cc2e\joltjni.dll` (jolt-jni 8.0.0).
2. Open a project with a few rigid bodies (e.g. the Feature Showcase). In the Project Settings window, next to
   **Physics FPS**, set **Physics backend** to **Jolt**, then press Play.
   Bodies should fall and collide. The console must not show
   `Warning: Could not load native physics library joltjni` or `joltjni load refused`.
3. Optional check, in PowerShell (read-only):
   ```powershell
   Get-WinEvent -FilterHashtable @{LogName="Microsoft-Windows-CodeIntegrity/Operational"; Id=3077; StartTime=(Get-Date).AddMinutes(-10)} |
     Where-Object Message -match joltjni
   ```
   No output means no Jolt DLL was blocked.

Agent-run: `build.sh test --tests "com.pafoid.skate.engine.physics3d.*"` (596 passed), including
ConcurrentNativeLoadTest, which loads fresh copies of the DLL from `%TEMP%`. The editor run in step 2 was not run by
the agent.
