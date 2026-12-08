# ANI-55: the dive-in plays from the top of the jump

`swim_dive_in` is now the dive only. It starts at the top of the jump and plays to the end: 0.53 s, 1.8 m on and
1.7 m down. The source's run-up and take-off are cut. Gameplay already moves the body along the clip from that highest
point (GPL-69), so the pose and the motion now start together. The animation no longer plays the run-up while the
body is already over the water.

The cut is made where the source's hips are highest, and the build checks that the clip's first pose is the source's
pose at that moment.

## Steps

1. Set up the pool, the deck and the skater as in `docs/testing/GPL-69.md` (Set-up, steps 1 to 6).
2. Press **Play**, climb onto the low deck, hold **Shift** to run toward the middle of the pool and press **Space** at
   the edge.
   - Check: as the skater leaves the deck it runs and jumps as before. From the top of the jump it goes head first,
     arms forward, into the water, and the body and the pose move together.
   - Check: no running steps in the air over the water.
   - Check: the dive ends under water (or treading), with no pop into the swim pose.
3. Optional: open the **Feature Showcase** scene, Animation area. `[Animation] Swim clip: swim_dive_in` now plays only
   the dive, pinned in place.
