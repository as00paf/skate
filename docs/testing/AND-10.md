# AND-10 manual test: the GL ES backend on GL ES 3.0

Branch: `agents/android`. AND-10 lets the GL ES backend run on GL ES 3.0 devices, like the emulators on the build
host. You cannot see a game on the phone yet: the player app arrives in AND-3. Everything below runs through the
build queue, from the repository root in WSL. The builder boots the emulator; do not start it yourself.

## A. On the emulator (GL ES 3.0)

1. `tools/herdr/build.sh android device --tests "com.pafoid.skate.android.GlesBackendDeviceTest"`
   Expected: exit 0, `tests: 3 run, 0 failures`, and `android device: emulator-5554, ... GL ES 3.0`. The three tests:
   - the backend reports `OpenGL ES 3.0` and takes the 3.0 path;
   - every engine shader in `assets/Shaders`, plus 15 feature variants, compiles and links on the emulator's
     GLSL ES 3.00 compiler;
   - a small scene (a texture, a texture array, a uniform block, two instances, a float render target) renders the
     expected texels, and the same frame after the EGL context is destroyed and recreated.
2. Open the job's `logcat.txt` (path printed by the command) and search for `SkateGles`.
   Expected: a `GL ES backend:` line with `backend=OpenGL ES 3.0`, `es32=false`, `colorBufferFloat=true` and
   `blockFormats=[ASTC_4X4, ETC2_RGB8, ETC2_RGBA8]`, then `Compiled 24 shaders and 15 variants as 300 es`.

## B. On the desktop, forced to the 3.0 path

3. `tools/herdr/build.sh gpu --tests "com.pafoid.skate.engine.render.rhi.gles.*"`
   Expected: exit 0, `tests: 13 run, 0 failures, 1 skipped` (the skip is ASTC on the Intel host, from AND-12).
   Windows may flash small windows while it runs.
4. Open `build/and10/report.txt` in the worktree.
   Expected: the title reads `OpenGL ES 3.0 vs OpenGL`, one line per showcase view, none marked `FAIL`. Views
   without the "Compressed" colour chart end with `max 0`; views with it differ on that cube only, exactly as in
   `build/and2/report.txt` (the 3.2 path).
5. Compare `build/and10/main-scene-gl.png` with `build/and10/main-scene-opengl-es-3-0.png`.
   Expected: identical images.

## C. Nothing changed on the desktop backends

6. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.rhi.gles.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line.
