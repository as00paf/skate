# REN-65: global snow cover, how to test

What changed: the scene's **Environment** has two new settings.
- **Snow Cover** (0 to 1) snows the whole scene in without editing biomes. Snow settles on high, flat ground first.
  As you raise it, the snow line comes down to the terrain's base. Steep slopes stay bare, and a thicker cover holds on
  steeper ones. Boards, footsteps and their sounds feel the snow too: the ground under them counts as snow wherever it
  looks mostly white.
- **Fresh Snow Clears Trails** (off by default): when the snow cover goes up during Play, tracks and footprints in
  snow disappear, as after a fresh snowfall. Lowering the cover never clears anything.

## Steps

1. Open the Feature Showcase and go to the **Terrain** area (the Hills).
2. Select the scene's Environment and drag **Snow Cover** slowly from 0 to 1.
   - Expected at about 0.1: a light grey dusting on the very top of the Hills only.
   - Expected at about 0.5: the upper half of the Hills is white; the lower slopes keep their grass.
   - Expected at 1: the whole of the Hills is white, down to the flat ground around them. The rocks on them and
     very steep sides stay bare.
   - Expected: the distant terrain whitens the same way.
3. Set Snow Cover back to 0.
   - Expected: the Hills are exactly as before.
4. Select the Hills, tick **Show Surfaces** in their Terrain component, then set Snow Cover to 1.
   - Expected: the white parts of the Hills show the snow colour (white) in the debug view.
   Untick Show Surfaces afterwards.
5. Go to the **Surfaces** area. Set Snow Cover to 0.3 and turn on **Fresh Snow Clears Trails**. Press Play and walk
   or ride across the **Snow slope** and the **Sand pit** so you leave tracks in both.
6. While still in Play, raise Snow Cover to 0.5.
   - Expected: the tracks in snow vanish at once. Tracks in sand or mud stay.
7. Lower Snow Cover to 0.4.
   - Expected: nothing is cleared.
8. Lay new tracks in the snow, then drag Snow Cover slowly from 0.4 up to 1 over several seconds.
   - Expected: tracks vanish as the cover rises, at most twice a second, and any track left during the drag is gone
     half a second after you stop. The game does not stutter while you drag.
9. Lay new tracks, then untick the checkbox in the Environment component's header and tick it again.
   - Expected: the tracks in snow vanish. Re-enabling an Environment with snow counts as a fresh snowfall.
10. Save the scene, reopen it.
   - Expected: both settings are kept. Older scenes open with no snow.

Automated:
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.terrain.surface.SnowCoverTest"`: the snow weight (snow
  line, slopes, light dusting), the surface queries under snow, the fresh-snowfall reset of snow trails only, a 10 s
  ramp clearing a bounded number of times plus once after it, re-enabling the Environment as a snowfall, and saving
  the settings.
- `tools/herdr/build.sh gpu --tests "com.pafoid.skate.engine.render.terrain.SnowCoverGpuTest"`: the Showcase Hills
  turn white at Snow Cover 1. Images in `build/ren65/`.
