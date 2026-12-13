# AND-2 manual test: the GL ES 3.2 RHI backend on desktop

Branch: `agents/android`. AND-2 adds a renderer backend, not a game feature. The phone does not run it yet: the player
app arrives in AND-3. So everything below runs on the desktop, through the build queue, from the repository root in
WSL. The GL ES context comes from the desktop driver (GLFW, `GLFW_OPENGL_ES_API`, 3.2), the same driver that runs
the OpenGL 3.3 backend.

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line (846 tests on 2026-12-11). This covers:
   - the GLSL translation (`GlslToGlesTest`);
   - the format fallbacks (`GlesFormatsTest`);
   - context loss over a fake GL ES (`GlesDeviceContextLossTest`);
   - the architecture guards (no LWJGL in `rhi/gles`).
2. `tools/herdr/build.sh gpu --tests "com.pafoid.skate.engine.render.rhi.gles.*"`
   Expected: exit 0, `tests: 6 run, 0 failures`. Windows may flash small windows while it runs.
3. `tools/herdr/build.sh gpu --tests "*TextureFormatsGpuTest" --tests "*PostProcessSharpnessGpuTest" --tests "*ShaderValidationTest"`
   Expected: exit 0. This checks that the desktop OpenGL backend is unchanged.

## B. Look at the frames

4. Open `build/and2/report.txt` in the worktree.
   Expected: the title reads `OpenGL ES vs OpenGL`, followed by one line per showcase view (the same views as
   QA-16), none marked `FAIL`.
   - Views without the "Compressed" colour chart end with `max 0`.
   - Views that show that chart can differ on its cube only, on less than 0.5% of the pixels. Desktop GL compresses
     that texture to S3TC, and GL ES has no S3TC, so it keeps the uncompressed texels.
5. Compare `build/and2/<view>-gl.png` with `build/and2/<view>-opengl-es.png` for `main-scene`, `main-post-all` and
   `showcase-materials`.
   Expected:
   - the two images look the same;
   - `<view>-diff.png` is black, except in `showcase-materials`, where only the third chart cube shows grey dots.
6. Open `build/and2-loss/report.txt`.
   This test renders `main-scene`, `main-post-all` and `showcase-ui-overview` twice on GL ES:
   - in the first run, the context is never lost;
   - in the second run, the GL ES context is destroyed and rebuilt before the views are drawn.

   Expected:
   - the title reads `GL ES restored vs GL ES never lost`;
   - each line shows `max 0` or `max 1`;
   - `<view>-gl-es-never-lost.png` and `<view>-gl-es-restored.png` look the same.

## What is not tested here

- A real device. The phone run comes with the player app (AND-3).
- The GL ES 3.0 tier (AND-10).
