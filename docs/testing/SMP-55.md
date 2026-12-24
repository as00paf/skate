# SMP-55: a flag and a caped figure in wind (Feature Showcase)

Cloth demo in the **Nature** area. Create a **new** project from the **Feature Showcase** template (an older project
has neither the objects nor their models) and open the `FeatureShowcase` scene.

## Steps

1. In the Hierarchy, expand `[Nature] Area`. Check: it holds `[Nature] Flag (cloth: Cycle wind)` and
   `[Nature] Caped figure (cloth: Cycle wind)`.
2. Press **Play**. In the *Demo areas* list, click **+ World**, then **Nature (pool, flag, cape: Cycle wind)**. Check:
   the camera flies to the pool. A teal and white flag is on a pole to its right, and a figure in a red cape stands in
   front of it.
3. Wait a few seconds. Check: the default wind is a breeze, so the flag flutters half raised and the cape sways to
   the right, away from the pool.
4. Click **Cycle wind** (top right) once: storm. Check: the flag stretches out from the pole and the cape flies up
   behind the figure, showing its yellow lining at times. Neither tears or jumps.
5. Click it again: calm. Check: after a few seconds the flag hangs along the pole and the cape hangs down the back,
   almost still.
6. Click it again: back to the breeze of step 3.
7. Press **Stop**. Check: the flag is a flat rectangle and the cape hangs straight. This is the rest pose; cloth only
   moves in Play.
8. Optional: set the game language to French and press Play. Check: under **World**, the entry reads *Nature (piscine, drapeau,
   cape : Cycle vent)*.

## Known limits

- The cloths simulate within 60 m of the camera. From the start view and **View zone** they hold the rest pose.
- The cape collides with the body only, not with the arms, the ground or the pool.
- The flag is an item worn by the pole. A `ClothComponent` on its own also draws (PHY-90): the blue banner beside the figure.
