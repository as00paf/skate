# GPL-69: into and out of the water (GPL-29 slice g3)

A swimmer (Player Controller › Water Response = Swim, with a Swim component) now gets into and out of the water
properly:

- **Wading out:** walking up a rising floor, the character swims until less than the **Exit Depth** share of the body
  is under water, then walks. Entering needs the higher **Enter Depth** share, so the change happens once, without
  flickering between swimming and walking.
- **Climbing out:** at the surface, facing an edge whose top is about at the waterline up to **Climb Out Height**
  (default 1 m) above the water, **Space** climbs out onto it with the parkour climb-up (the 1 m mantle). This needs a
  **Traversal (Parkour)** component with **Ledges** ticked on the character.
- **Hop:** **Space** at the surface with no edge in reach only hops: the body pushes up at **Hop Speed** for **Hop
  Time**, then floats back.
- **Diving in:** a running jump that reaches water at least **Dive In Depth** deep (default 2 m), running at **Dive
  In Speed** or more and falling at **Dive In Fall Speed** or more, dives in head first. The body follows the
  `swim_dive_in` clip's root movement from its highest point (or a built-in arc of the same size when the clip is
  missing), then treads water if the head ends out, or idles under water.
- **Splashes:** entering or leaving the water at **Splash Speed** (default 2 m/s) or more bursts REN-64's
  `water_splash` particles on the surface, once. A dive-in always splashes. Wading in or out slowly does not.
- **Events** for games: `SwimDived` (a dive from the surface, or a dive-in with `diveIn = true`) and `SwimSurfaced`
  (back up from under water), once per change.

New **Swim** fields, with English and French tooltips: Climb Out Height, Hop Speed, Hop Time, Dive In Speed, Dive In
Fall Speed, Dive In Depth, Splash Speed. **Live State › Swim State** can now read **DIVE_IN**.

Known limit: the Animator cannot start a clip part way, so the `swim_dive_in` animation plays from its run-up while
the body already follows the arc from its highest point. The arc itself is right; the pose catches up within the
clip. (Asked of the animation agent.)

## Set-up

1. Create a project from the Skate game template (or open one) and open **MainScene**.
2. Add water: **GameObject › Water**, Size X and Z 20, Depth 4, **Position Y 2.5**, on flat ground away from the
   ramps. Its surface is at Y 2.5.
3. A deck to climb onto: right-click the viewport › **Create › Cube**. Position X 8, Y 1.4, Z 0; Scale X 4, Y 2.8,
   Z 4. Its top is 0.3 m above the water.
4. A wall too high to climb: another Cube at Position X -8, Y 2.25, Z 0; Scale X 4, Y 4.5, Z 4 (2 m above the
   water).
5. A ramp out: another Cube at Position X 0, Y 1.2, Z 9; Scale X 4, Y 0.2, Z 12; Rotation X about -15, so that it
   runs from the bottom inside the pool to above the surface past the pool's edge (if it slopes the wrong way, use
   +15).
6. Select the Skater: set **Player Controller › Water Response** to **Swim**, add a **Swim** component and a
   **Traversal (Parkour)** component (Add Component › Gameplay), and check **Ledges** is ticked on it.

## Steps

1. Press **Play**, get off the board if riding (E), and walk into the water away from the cubes until the skater
   swims.
2. Swim to the low deck (X 8), face it from the water and press **Space**.
   - Expected: the skater climbs up the deck face and stands on its top. No hop first, no hang.
3. Jump back in, swim to the high wall (X -8), face it and press **Space**.
   - Expected: only a small hop up and back down; the skater keeps treading water.
4. Press **Space** in open water.
   - Expected: the same hop.
5. Swim to the ramp's low end and swim up it slowly (no Shift).
   - Expected: the skater changes from swimming to walking once, about waist deep, and walks out. Walking back down
     it starts swimming again once, deeper. No back-and-forth between the two at the change. No splash.
6. Swim up the ramp again holding **Shift**.
   - Expected: a splash on the surface as the skater leaves the water.
7. Climb onto the low deck, hold **Shift** to run toward the middle of the pool and press **Space** at the edge.
   - Expected: a splash where the skater reaches the water, then a head-first dive forward and down, ending under
     water (or treading if it stayed shallow). **Swim › Live State › Swim State** reads DIVE_IN during the dive.
8. Walk (no Shift) off the deck edge into the water.
   - Expected: no dive-in: the skater drops in and treads or swims normally. A splash if it fell fast.
9. Set the Water's **Depth** to 1.5 and repeat step 7.
   - Expected: no dive: the water is too shallow, the skater lands and wades.
10. Switch the editor language to French: the new Swim fields read Hauteur de sortie, Vitesse du bond, Durée du bond,
    Vitesse de plongeon, Vitesse de chute du plongeon, Profondeur du plongeon, Vitesse d'éclaboussure.

## Headless checks

- `SwimEntryExitTest`: wading up a slope with rippling depth changes to walking once; wading in starts swimming once;
  a jump at the surface hops for the hop time then floats; a running jump into deep water dives in along the arc,
  head first, and ends under water or treading; shallow water, a slow step or no fall does not dive in; the arc
  starts at the clip's apex and turns to the heading.
- `TraversalClimbOutTest`: a jump at a reachable pool edge climbs out onto the deck through CLIMB_UP; an unreachable
  edge, no edge, ledges off or a move already playing does not climb; the reach is the waterline up to Climb Out
  Height above it.
- `SwimSystemTest`: a running jump into the pool dives in with the dive-in clip, one `SwimDived` and one splash on the
  surface, and ends under water; surfacing and diving publish once each, with no splash; leaving the water fast
  splashes, slowly does not.
