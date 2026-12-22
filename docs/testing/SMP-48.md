# SMP-48 — Showcase Rendering and Physics zones

The eleven areas still on the grey floor's three front rows left it for two districts south of it (toward the start
camera), across a 10 m street from its near edge (z = 36):

- **Rendering** (`Floor rendering`, x = -78 to -1, z = 36 to 87.5): far row `Lights`, `Shadows`, `Materials`
  (20 m apart), near row `Particles`, `PostFX`, and `Fog` at the east end, its eight posts running 35 m back from the
  tower toward the grey floor.
- **Physics** (`Floor physics`, x = -1 to 72, z = 36 to 91): far row `Physics`, `Joints`, `Vehicle` (20 m apart), near
  row `Destruction` and the 40 m `Surfaces` lanes.

The two floors meet at x = -1, so the street between them is floor too; each zone's footprints are at least 6 m from
every other area's footprint and at least 10 m from the grey floor and from the other zone. The grey floor keeps only
the World areas (Nature, Terrain, Items, City, Swim) until the World slice.

## Setup

1. Create a fresh sample: **File > New Project > Feature Showcase** (or `skate sample feature-showcase --dir C:\temp\smp48`).
2. Open the `FeatureShowcase` scene and press **Play** (editor), or pack and run the game.

## Steps

1. The start view: the island and the grey floor at the back, the Characters floor on the left and the Systems floor
   on the right as before, and in front of the grey floor two new floors side by side: Rendering on the left (the
   glowing sphere of Lights, the Shadows pillar, the Materials spheres; nearer, the Particles emitters and the
   PostFX walls; on its right edge the Fog tower with its orange posts), Physics on the right (box stack, pendulum,
   the blue toy car between its yellow barriers; nearer, the Destruction crates and the long striped Surfaces lanes).
   The grey floor's front half is empty.
2. In the legend, click **Lights**, **Shadows**, **Materials**, **Particles**, **PostFX**, **Fog**, **Physics**,
   **Joints**, **Vehicle**, **Destruction** and **Surfaces** in turn: each flies to its own area, whole, with bare
   floor around it; no other area's objects stand in the frame (before, Lights, Shadows, Physics and Joints sat 3 m
   apart, and Fog's posts ran through Destruction and Surfaces).
3. **Fog**: click **Cycle fog** (top right) a few times: the eight posts recede from about 4 m to 34 m from the view,
   so each fog curve still fades them one after another.
4. **Vehicle**: with the Vehicle view, hold **I** (drive) then **N** (brake): the car drives toward the front barrier
   and stops before it, as before.
5. **Destruction**: within two seconds of Play the weak crate shatters on landing, the medium one cracks, the strong
   one holds.
6. **Surfaces**: press **T** near `[Surfaces] Skater`, **E** to get on the board and ride the lanes away from the
   camera (sand, ice, snow on the left; the six ground lanes). Ride on north across the Physics floor: it meets the
   Systems floor with no gap.
7. Open the map (**Map** button under the minimap): the Rendering and Physics floors and their pads show south of the
   grey floor, the whole map fits.

## What the tests cover

- `ShowcaseLayoutTest`: both zones hold exactly their areas, each footprint 6 m clear of every other footprint; both
  floors start at the grey floor's near edge, meet each other at `RENDERING_FLOOR_EAST_EDGE`, cover their footprints,
  overlap no other zone floor, and are drawn where the table puts them; every pad is a 10 m street from the grey floor
  and between the zones; the Fog posts recede from the tower inside the Fog footprint. The known-clash list lost every
  pair with a Rendering or Physics area (only Nature, Terrain, Items and City pairs are left).
- Scenarios (`skate test <project>`): the 14 Rendering and Physics area scenarios (`lights`, `shadows`, `materials`,
  `particles`, `fog`, `postfx`, `physics`, `joints`, `vehicle`, `vehicle-drive`, `vehicle-brake`, `vehicle-steer`,
  `destruction`, `surfaces`) check the same objects at the moved positions; 35 of 35 pass.
- `shots/overview` and `shots/surfaces` were re-baselined: the overview shows the two new floors in front of the grey
  floor; the Surfaces skater's camera now looks north over the street toward the Systems floor instead of over the
  old grey-floor rows.

## Known

- The Surfaces skater swims, but the Swim basin is still at the grey floor's near left corner, about 90 m from the
  Surfaces start line; the World slice moves Swim.
