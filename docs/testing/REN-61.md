# REN-61 — Trails: TrailStore, deformation field and trail shading: how to test

Trails are what wheels and feet press into sand, snow, mud and dirt (REN-44 §4). This task adds:

- the **trail store**: the trails of each terrain, kept on the CPU. They stay when chunks stream out and back, and
  are cleared only when the world changes (a reroll or recipe change).
- the **deformation field**: a 100 m texture around the camera, filled from the store.
- **trail shading** on the terrain: the ruts darken and their walls catch the light. The depth is shading only: the
  mesh itself does not sink (that comes with REN-62).

Nothing in the game presses trails yet: the wheel, foot and bail writers come with GPL-49, and the editor's
*Clear trails* button and deformation overlay with EDT-136. Until then you can check one thing in the editor and see
the rest in the automated tests and their pictures.

Start from a project that has the Feature Showcase (`.\gradlew.bat run`, File > New Project).

1. **Trail Decay setting.** Open the `FeatureShowcase` scene, select the scene and open its **Environment** component.
   Just above the **Wind** section there is a new field, **Trail Decay** (hover it: tooltip), with *By Surface* (the
   default), *Never* and *Fast*. Pick *Never*, save the scene and reopen it: it still says *Never*. In French
   (Preferences > Language > Français) it reads *Effacement des traces* with *Selon la surface*, *Jamais* and *Rapide*.
2. **Nothing else changes.** Fly over the `Terrain` pad and around the showcase: the terrain looks exactly as before.
   No trails exist yet, so the field is not even created.
3. **What trails look like.** On a machine with a GPU, run
   `.\gradlew.bat :testGpu --tests "*TrailFieldGpuTest"`. The test sets every layer of `[Terrain] Hills` to sand,
   presses ruts every 0.5 m across it, then flies the camera 400 m away and back. Open the pictures it writes:
   - `build/ren61/before.png`: the mound as usual.
   - `build/ren61/trails.png`: the same view with dark stripes running across the whole mound, slopes and grassy top
     alike. Every layer is sand, so all of it takes trails.
   - `build/ren61/back.png`: after the camera came back, the same stripes are in the same places: the field was
     rebuilt from the store without gaps or seams. The mound's skirt at the bottom right can differ slightly
     because other terrain chunks streamed in meanwhile; that is the terrain streaming, not trails.
4. **Automated.**
   - `.\gradlew.bat :test --tests "com.pafoid.skate.engine.terrain.surface.*"` covers stamping, decay and memory:
     - stamps sink to each surface's depth; rock, concrete, ice and water take none, and dirt takes footprints but
       no wheel ruts;
     - sand fills in over 10 minutes, snow keeps its tracks, and the scene's *Never* and *Fast* override that;
     - the 16 MB cap drops the oldest trails far from the player first and logs once;
     - trails survive chunks unloading and reloading, and a reroll clears them.
   - `--tests "com.pafoid.skate.engine.render.terrain.*"` covers the field following the camera: it uploads only the
     strips that come into view and the tiles that changed, and stamps stay at their world position.
