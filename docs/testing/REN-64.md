# REN-64: surface particle presets, how to test

What changed: the engine now has a particle burst for each surface that raises particles (`SurfaceParticles`): sand
puff, snow spray, dirt kick, water splash, grind sparks, concrete dust and brick dust. The dust ones take on the
ground's colour, read from the terrain's macro colour map, so dust on a red beach is red. Sparks and splashes keep their
own colours.

Nothing triggers them in the game yet: landings, sharp turns and bails will play them once gameplay calls them (a
skate-gameplay follow-up). There is nothing to check by hand until then.

Automated:
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.particles.*"`:
  - every particles id of the built-in surfaces loads a preset; surfaces without particles, and unknown ids, raise
    nothing;
  - each preset is a valid burst that fades out;
  - the ground colour tints dust but not sparks or splashes, never the alpha, and the burst spawns with that colour;
  - the macro colour is filtered between texel centres and clamped at the terrain's edges.
