# AND-12 manual test: GL ES uploads cooked ASTC and ETC2 textures as they are

Branch: `agents/android`. AND-12 adds a GPU upload path, not something you can see in the editor: the phone player
arrives in AND-3, and the asset loader starts using this path once AST wires it in. These checks run through the build
queue, from the repository root in WSL. The emulator is booted by the builder; do not start it yourself.

## A. On the emulator

1. `tools/herdr/build.sh android device --tests "com.pafoid.skate.android.CookedTextureUploadTest"`
   Expected: exit 0, `tests: 3 run, 0 failures, 0 skipped`, and a line `android device: emulator-5554, ... GL ES 3.0`.
   The three tests cook a 20x12 gradient with alpha to ASTC 4x4, ETC2 RGBA8 and ETC2 RGB8, upload every mip level
   with `glCompressedTexImage2D`, read each level back texel by texel, and compare it with `Astc.decode` and
   `Etc2.decode`. ETC2 must match exactly. ASTC may differ by one per channel: the ASTC spec leaves the final
   rounding to the GPU, and the emulator truncates where the engine's decoder rounds.
2. Optional, with a phone plugged in (USB debugging on): the same command with `--serial <your phone's serial>`
   (`adb devices` lists it). Expected: the same result. If the phone's GPU has no ASTC, the ASTC test is skipped.

## B. On the desktop GL ES context

3. `tools/herdr/build.sh gpu --tests "com.pafoid.skate.engine.render.rhi.gles.*"`
   Expected: exit 0, `tests: 10 run, 0 failures`. On the build host (Intel Arc Pro B390) one test is skipped:
   `GlesBlockTextureGpuTest > Astc_EveryLevel_MatchesAstcDecode`, because that driver lists ASTC but refuses to
   upload it, and the device detects that. The three ETC2 tests, including the one after a simulated context loss,
   must pass.
4. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.rhi.gles.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line. `GlesBlockTextureTest` covers the format list (ASTC refused on upload,
   ASTC not listed), the GL formats matching `Ktx2.glInternalFormat`, context loss, and the refused calls (RGBA
   upload, region upload and mip generation on a block texture).
