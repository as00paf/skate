# CLI-29: a headless scenario after a capture in the same `skate test` run

Before the fix, the capture's hidden render window left its OpenGL device registered for the whole process. A
headless scenario run afterwards saw that device, so the destruction area's breaking crate uploaded debris meshes
from a thread with no GL context, and the JVM crashed (`No context is current`, in `RuntimeMeshPool.upload`).

You need an installed engine on the PATH (`tools/herdr/build.sh dist`, or `gradlew.bat installDist`) and a desktop
session with a GPU. The capture opens a hidden window, so nothing shows on screen.

1. Create a fresh Feature Showcase:
   ```
   skate create Cli29 --dir %TEMP% --template feature-showcase
   cd %TEMP%\Cli29
   ```
2. Run a capture scenario, then the headless destruction scenario, in one session:
   ```
   skate test . Scenarios/shots/overview.scenario.json Scenarios/areas/destruction.scenario.json
   ```
   Expected: exit code 0, both scenarios `pass`, and no JVM crash or `hs_err_pid*.log` in the folder.
3. Run every scenario in one run: `skate test .`. Expected: exit code 0 and no `fail` lines. The windowed scenarios
   show as `skipped`, which is expected without `--windowed`.

The agent ran these checks: `CaptureThenHeadlessGpuTest` runs steps 2 and 3 in one editor session on the real
render host, and `GlRenderHostDeviceTest` checks that the device is lent only for the duration of each
render-thread call.
