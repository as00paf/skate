# SMP-47 — Showcase Characters zone

The four Walker-driven areas (Animation, AI, Prefabs, Weapons) left the grey floor for their own district west of
it, the **Characters** zone, on its own floor (`Floor characters`) joined to the grey floor's left edge by a 10 m
street. Every footprint in the zone is at least 6 m from every other area's footprint. Rows, from the camera:
Animation with AI 24 m east of it on the same row, then Prefabs, then the 28 m Weapons lane along the zone's far
(island) edge. The start (Overview) view frames every pad, the new zone included. The other grey-floor areas did not
move.

## Setup

1. Create a fresh sample: **File > New Project > Feature Showcase** (or `skate sample feature-showcase --dir C:\temp\smp47`).
2. Open the `FeatureShowcase` scene and press **Play** (editor), or pack and run the game.

## Steps

1. The start view: the grey floor in the middle with the island behind it, the Systems floor on the right and, on
   the left, a second floor holding the Characters zone: nearest the camera the Animation characters (left) and the
   AI wall and pen (right), behind them the long Prefabs row, and at the back the Weapons lane with its dark backstop
   at the east end. The Characters floor meets the grey floor with no gap and does not touch the island.
2. In the legend (top left), click **Animation**, **AI**, **Prefabs** and **Weapons** in turn: each flies to its own
   area, whole, with bare floor around it; no other area's objects show in the frame (before, the Weapons lane sat
   0.5 m from the Shadows and Physics pads and AI overlapped Fog and Destruction).
3. Click **Animation**, select `[Gameplay] Walker (engine components only)` and press **T** (Take Control). Walk east
   (right) about 20 m into the AI pad: the guard spots you, chases and shoots, the Rusher presses against its fence,
   the follower trails you. At the Walker's start the enemies do not react (they are over 20 m away).
4. Press **C** to cycle the cameras: the first camera after the free one is the first-person camera on
   `[Animation] Character`, so the cycle still starts at the Animation area.
5. Click **Weapons**, select `[Weapons] Player`, press **T**: the lane runs east (left click fires, R reloads); the
   targets and dummies stand in the lane and the backstop stops the shots.
6. Open the map (**Map** button under the minimap): the Characters floor and its four pads show west of the grey
   floor.

## What the tests cover

- `ShowcaseLayoutTest`: the Characters zone holds exactly its four areas, each footprint 6 m clear of every other
  footprint; AI lies east of Animation on its row and its enemies are farther than their sight from the Walker's spot;
  the Weapons lane runs along the zone's far edge with the other three areas south of it; the Characters floor covers
  its footprints, ends at the grey floor's left edge, stays off the island and the swim basin, and is drawn where the
  table puts it; the known-clash list lost every pair with a Characters area.
- `FeatureShowcaseTest`: the ledge-wall traversal reads its positions from the Animation area's centre.
- `FeatureShowcaseAiTest`: the navigation box stands on a floor; the Play test runs on the Characters floor and
  checks the guard's route points sit on the area's route.
- `FeatureShowcaseAiTest`'s Play test now prepares the loaded scene as the scene manager does (parents linked,
  components initialised). Before, the guard's route points ignored their parent and the guard patrolled toward the
  points' local offsets read as world positions; at the old spot that happened to lead it to the Walker.
- Scenarios `areas/{animation,ai,prefabs,weapons,walker}` pass headless with the new positions (all 35 showcase
  scenarios pass).
- `shots/overview` and `shots/surfaces` were re-baselined: the overview shows the Characters floor west of the grey
  floor; the Surfaces view no longer has the Animation characters and Prefabs pieces behind its lanes.
