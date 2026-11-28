# AUD-15 manual test: water sounds set on the pool's WaterComponent

The pool's `WaterComponent` now carries its own water sounds. Empty fields fall back to the engine defaults (`AudioSystem.waterAudio`).

1. Open `FeatureShowcase` and select `[Nature] Pool`. On its `WaterComponent`, `ambienceClip` is `engine:Sounds/Water/water_ambience_loop.wav`, `ambienceVolume` is `0.5`, and `splashClips` lists the three `splash_0N.wav` clips. (The collapsible **Audio** section that shows these fields comes with REN-52.)
2. Press **Play** and fly to the pool. The water ambience fades in as you get near the edge and fades out past about 30 m.
3. With Play still running, set `ambienceVolume` to `1`. The ambience gets louder at once, with no restart. Set it to `0`: it goes silent.
4. Still in Play, point `ambienceClip` at another sound (for example `engine:Sounds/Water/splash_01.wav`). The loop restarts with the new clip. Clear the field: the default ambience comes back.
5. Let the floating props (crates, ball, log) drop into the pool. Each one splashes as it enters. A harder impact splashes louder.
6. Add an `AudioComponent` to the pool. The ambience and splashes keep playing (the old `AudioComponent` override no longer mutes water sounds).
7. Press **Stop**. All water sounds stop.
