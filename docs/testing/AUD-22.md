# AUD-22 manual test: underwater listener filter

When the listener goes below a water surface, everything you hear except the UI becomes muffled: a strong low-pass and
a little underwater reverb, faded in over 0.2 s. It fades back when the listener comes up. It uses the same test as
the underwater view, and works for bounded water (`WaterComponent`) and the ocean (`OceanComponent`).

The listener is the object with an `AudioListener` component, or else the active camera. In the Feature Showcase it is
the scene's `Camera` object, the free-fly camera you see through in Play.

The settings are in the engine's audio config (`AudioConfig.underwaterEnabled`, `underwaterLowPass` 0.12,
`underwaterFade` 0.2 s, `underwaterReverbSend` 0.3). They are not in the editor's Audio settings window yet.

## Bounded water (the Showcase pool)

1. Open `FeatureShowcase` and press **Play**.
2. Fly the camera to `[Nature] Pool`, the tiled pool in the nature area: W/S forward and back, A/D sideways, E/Q up and
   down, Shift to go faster, hold the right mouse button and drag to look. Near the pool you hear its water ambience.
3. Fly down below the water surface (press Q). The view turns to underwater fog, and within a fraction of a second the
   ambience sounds dull and far away, as if your head were under water. Sounds from elsewhere are muffled too.
4. Fly back up above the surface (press E). The ambience is clear again within a fraction of a second.
5. Dip in and out a few times: the change is a quick fade each time, never a click.

## The ocean

1. In `FeatureShowcase` (in edit mode), create an empty object and **Add Component > Ocean**. Set `seaLevel` to 0
   and `shoreMask` to `NONE`, so the sea is everywhere at floor height.
2. Press **Play**. Fly the camera to the pool again so you hear its ambience. Move a few metres to one side of the pool
   (the pool hides the sea right under itself), then fly down below the floor (Q) into the sea. The view turns to
   underwater fog and the sound becomes muffled. Fly back up (E): it is clear again.
3. Stop and remove the ocean object (or don't save the scene).

## What should not change

- Above water, everything sounds as before this change.
- In the Showcase audio area, the `[Audio] Reverb zone` still gives the music its cave reverb.
