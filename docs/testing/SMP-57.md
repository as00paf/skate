# SMP-57: surface zone demo in the Audio area

Branch: `agents/samples`. AUD-34's surface zone demo (an asphalt strip with a glass, a puddle and a gravel zone)
moves out of the Surfaces lanes into the empty slot the layout kept east of the Audio pad
(`ShowcaseLayout.AUDIO_PUDDLE_SLOT`). Its objects are renamed `[Audio] ...`, and a walker now stands at the strip's
south end so you can cross it without bringing the Surfaces skater over. These steps replace part B of
`docs/testing/AUD-34.md` (its object names and place are out of date).

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.showcase.FeatureShowcaseSurfaceZoneAudioTest" --tests "com.pafoid.skate.templates.showcase.ShowcaseLayoutTest"`
   Expected: exit 0. The audio test walks a character over the puddle (an asphalt step plus a splash each time) and the
   gravel (gravel steps, no asphalt). The layout test checks that the slot holds exactly the strip, its three zones and
   their decals, each one inside the slot, and that the slot is clear of every other pad.
2. With a CLI built from this branch, create a Feature Showcase project and run `skate test <project>`.
   Expected: 35 scenarios pass. `areas/audio` checks that `[Audio] Asphalt strip` is at (59, 0.015, 27) and that
   `[Audio] Walker (T, then W across the zones)` stands on the floor at (59, 0, 31.6). Both shots match:
   `shots/surfaces` has no strip any more (0 pixels differ from its baseline), and `shots/overview` was re-baselined
   to show the strip next to the Audio pad.

## B. Feature Showcase, editor Play (speakers on)

1. Create a new **Feature Showcase** project (or open an existing one and regenerate the scene) and open the
   `FeatureShowcase` scene. In the Hierarchy, expand `[Audio] Area`.
   - Expected: `[Audio] Asphalt strip`, `[Audio] Glass shards zone (Layer)`, `[Audio] Puddle zone (Layer)`,
     `[Audio] Gravel zone (Replace)`, a `... decal` for each zone, `[Audio] Walker (T, then W across the zones)` and
     `[Audio] Walker camera`. The `[Surfaces] Area` no longer has an asphalt strip or zones.
2. Press **Play**, then click **Audio** in the overlay legend.
   - Expected: the camera frames the teal Audio pad and, to its right, a dark strip running away from the camera,
     with a pale patch (glass), a blue patch (puddle) and a beige patch (gravel), in that order from the near end. The
     walker stands at the near end of the strip.
3. Press **T**.
   - Expected: you control the walker and the view switches to `[Audio] Walker camera`, behind it.
4. Hold **W** to walk up the strip.
   - Expected: on the dark strip outside the patches, plain asphalt footsteps. On the pale patch, each step is the
     asphalt step plus a bright crunch. On the blue patch, the asphalt step plus a splash. On the beige patch, gravel
     steps (duller, grittier) instead of the asphalt step. Between the patches the plain asphalt steps come back.
5. Select `[Audio] Puddle zone (Layer)` in the Hierarchy and look at its **Surface Zone** inspector.
   - Expected: **Surface** `puddle`, **Mode** Layer, **Shape** Box, **Falloff** 0.2, **Priority** 0.
6. Still in Play, set its **Mode** to Replace and walk across the blue patch again.
   - Expected: splashes only, no asphalt step.
7. Optional (the rolling sound): click **Surfaces** in the legend, press **T** near `[Surfaces] Skater`, **E** to get
   on the board, and ride north (away from the camera) across the Physics floor onto the Systems floor (SMP-48 put
   Surfaces south of it), then onto the strip from its near end.
   - Expected: the asphalt roll keeps going, with a wet swish on top while the wheels are on the blue patch, fading at
     its edge.
8. Press **Stop**.

Not run by the agent: the listening steps (B.4, B.6, B.7) need speakers; the automated audio test covers B.4 on a
fake audio device.
