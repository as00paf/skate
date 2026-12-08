# REN-41: the water pass honours `useFbo`, how to test

## Nothing to test by hand

Neither the editor nor the game draws the scene straight into the window (`useFbo = false`) today, so there is no
way to see this change by hand. With the default (`useFbo = true`), the water pass is unchanged.

## What changed

Without `useFbo`, the other scene passes draw into the window's back buffer. The water pass used to draw into the
off-screen frame buffer anyway, which is never shown. Now it draws into the back buffer too, at the window's size:
- **No scene copy:** the RHI cannot copy the back buffer. Blits read render targets only, and the window's depth
  format is not the scene's.
- **Fallback:** the water samples a 1 × 1 copy cleared once to black and far depth. It looks like open water of its
  own `depth`: the absorption colour, IBL reflections, waves and lighting, but no refraction, no screen-space
  reflections and no shore foam.

## Automated

`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.renderer.passes.WaterPassTest"`:
- **Without `useFbo`:**
  - nothing is copied and the frame buffer is never touched;
  - the fallback is cleared once and reused;
  - the water draws into the back buffer with the presented viewport and the window's screen size;
  - SSR is off;
  - `destroy()` frees the fallback.
- **With `useFbo`:** the water still copies the scene and draws into the frame buffer.
