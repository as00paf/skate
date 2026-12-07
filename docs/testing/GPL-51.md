# GPL-51: LocomotionComponent limits and per-component animations

## Steps

1. Open a Skate Game project (`MainScene`) and select **Skater** in the Hierarchy. Find the **Locomotion** component in
   the Inspector.
2. Drag **Walk Speed**, **Run Speed**, **Acceleration**, **Rotation Speed**, **Jump Impulse**, **Take Off Time**,
   **Coyote Time** and **Min Air Time** to the left.
   - Expected: none of them goes below 0.
3. Drag **Move Dead Zone**, **Run Input Threshold** and **Air Control** both ways.
   - Expected: each stays between 0 and 1.
4. Open the Feature Showcase, select the walker character with a Locomotion component, and change one entry of its
   **Animations** map. Then go back to `MainScene` and look at the skater's Locomotion **Animations**.
   - Expected: the skater's map is unchanged; each component has its own map.
