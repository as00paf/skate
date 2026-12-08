# REN-63 — Real trail depth in deep snow and mud: how to test

Tracks in snow and mud now really sink into the ground instead of only looking deep:

- **Trail patch:** under the camera, a finer 25 cm mesh (32 m square) replaces the 1 m terrain mesh wherever deep
  surfaces (snow, mud: more than 5 cm of sink) carry trails, and it sinks by the trail depth. Ruts cut into the
  terrain's silhouette and footprints have real walls.
- **Near chunks:** the closest terrain chunks (full detail) also sink their 1 m points, so tracks just outside the
  patch are not perfectly flat either.
- **Unchanged:** sand trails (4 cm) stay shading-only, as before. Physics still walks on the undeformed ground.

Nothing presses trails in the game yet (GPL-49 brings the wheel and foot writers), so the human check is the GPU test's
pictures.

1. **Nothing changes without trails.** `.\gradlew.bat run`, open the `FeatureShowcase` scene and fly over the
   `Terrain` pad: it looks exactly as before.
2. **Real depth.** On a machine with a GPU, run `.\gradlew.bat :testGpu --tests "*TrailPatchGpuTest"`. It sets every
   layer of `[Terrain] Hills` to snow, presses two 12 cm wheel ruts and a line of footprints, and looks along them from
   1.4 m up. Open the pictures in `build/ren63/`:
   - `snow.png`: the mound covered in snow, no tracks;
   - `shading.png`: the tracks with the old shading-only depth: dark stripes, but the crest's outline is smooth;
   - `geometry.png`: the same tracks with real depth: the ruts cut notches into the crest's outline against the sky,
     and the footprints are visibly hollow. There must be no hole, crack or step at the patch's edge.
   The test output also prints the terrain's GPU time with and without real depth (on the development machine:
   472 µs and 485 µs, so the patch costs about 13 µs; the budget is 200 µs).
3. **Automated.** `.\gradlew.bat :test --tests "com.pafoid.skate.engine.render.terrain.*"` checks the patch covers its
   square once at 25 cm and lies exactly on the terrain (also where chunks meet), follows the camera in 2 m steps
   (rebuilt only then), appears only for deep trails, and that the 1 m chunks under it give way to it.
