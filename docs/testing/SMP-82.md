# SMP-82: Weapons and Swim give the right character

**T** takes the character nearest to the camera. The Weapons button now stops behind the firing line, next to the
shooter, and the Swim pad has its own swimmer with a skateboard. Only new Feature Showcase projects get this.

## Steps

1. In the editor, **File > New Project** with the **Feature Showcase** template. Open the `FeatureShowcase` scene and
   press **Play**.
2. In the legend (top left) open **Characters** and click **Weapons**. Wait until the camera stops.
   - Expected: you look down the range from behind the two guards, with the targets in front of you.
3. Press **T**.
   - Expected: first person view with the pistol. **W** walks down the range and left click fires.
4. Press **T** again.
   - Expected: the view from step 2 comes back.
5. Open **World** and click **Swim**. Wait until the camera stops.
   - Expected: the row reads "Swim (T takes control; breath, R / Y: board)", not cut off. A skater stands on the pad,
     facing the pool.
6. Press **T**, then hold **W**.
   - Expected: the camera goes behind that skater. He walks into the pool and swims.
7. Hold **Ctrl** to dive, then **Space** to rise.
   - Expected: the breath meter shows under water.
8. Swim to the pool's edge at the pad, climb out with **Space**, then press **R** (gamepad **Y**).
   - Expected: his skateboard comes to his hand.

## Automated

`skate test <project>` runs `areas/weapons-take-control` and `areas/swim-take-control`: they open the station from the
legend with the keyboard, wait for the camera, press T and walk. The Walker must not move.
