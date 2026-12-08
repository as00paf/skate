# TLG-20: Big Island sample (slice 1)

Setup: in the editor, **New Project**, pick the **Big Island** template, any name. The project opens on the `BigIsland` scene.

## In the editor

1. Look at the viewport.
   - Expected: an island under a sky, seen from above a flat plateau with six skatepark pieces on it (kicker, funbox, grind box, rail, manual pad, quarter pipe). The pieces stand on the plateau: none floats or sinks.
2. Select `Island` in the Hierarchy.
   - Expected: Properties shows a Terrain of size 4096, Streaming set to ON, and one stamp in the stamp list.

## In Play

3. Press **Play**. Hold the right mouse button and drag to look around; use W/S/A/D to fly, E/Q to go up and down.
   - Expected: the camera flies at a steady speed; the plateau and the park stay where they were.
4. Hold **Shift** and fly forward (W) away from the plateau for about 30 seconds, over hills and the beach.
   - Expected: the ground ahead keeps its shape and fills in detail as you approach. You never see holes, gaps, black areas or cracks between ground pieces, and there is no visible stutter. (Distant ground is coarser on purpose.)
5. Turn around and fly back to the plateau with Shift held.
   - Expected: the same island on the way back (the same hills in the same places), and the park is still on the plateau.
6. Stop Play.

## In an export

7. **File > Export Project** (defaults), run the exported game, and repeat steps 3 to 5.
   - Expected: the same as in Play.

Not testable yet: the streaming stats overlay and the stateful crates (break, throw, fly away and back, save and load). See `docs/design/TLG-20.md`.
