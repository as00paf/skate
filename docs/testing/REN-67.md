# REN-67 — Terrain streaming stats overlay: how to test

Any scene can now show the terrain streaming stats, in the editor, in Play and in the exported game. The switch is in
the scene's **Environment** component, so every game has it.

Start from any project with a streamed terrain (`.\gradlew.bat run`). The Feature Showcase's terrain is small and
does not stream, so its stats stay at 0. A terrain with **Streaming** set to *On* and a size of 1 km or more shows
real numbers.

1. **The switch.** Select the scene and open its **Environment** component. Under **Trail Decay** there is a new
   checkbox, **Streaming Stats** (hover it to see its tooltip). It is off by default. In French
   (Preferences > Language > Français) it reads *Stats de streaming*.
2. **The overlay.** Tick it. A dark panel appears at the top-left of the view, where in-game UI is drawn:
   - **Terrain streaming** (yellow title);
   - `resident N, queued N, far tiles N`;
   - `upload X ms, worst frame X ms` (the worst frame of the last 2 seconds);
   - `GPU X MB, CPU X MB, state N B`;
   - `frozen focus N, triangles N, trail tiles N`;
   - then one line per streamed terrain, starting with the terrain's name (resident, queued, loading, cache, KB,
     state).

   The numbers change about four times a second, not every frame, so you can read them.
3. **In Play.** Press Play and fly away from the start: *resident* and *queued* go up while chunks load and drop back
   once the queue drains. A hitch shows in *worst frame* for 2 seconds.
4. **Off again.** Untick it: the panel disappears. Save the scene with it ticked and reopen it: still ticked. Scenes
   saved before this change open with it off.
5. **Exported game.** An exported game shows the panel exactly when the scene has the checkbox ticked.

Automated: `.\gradlew.bat :test --tests "com.pafoid.skate.engine.render.terrain.TerrainStatsOverlayTest"`. It streams
a 1 km terrain, checks the panel and the lines (including the terrain's own line) when the switch is on and that
nothing is drawn when it is off. It also checks the 2-second worst frame, the refresh rate, and that the switch is
saved.
