# SMP-49 — Showcase World zone

Branch: `agents/samples`. The grey floor (60 x 70 m, x = -30 to 30, z = -34 to 36) is now the **World** zone. The
other four zones have left it, and its five areas no longer crowd each other:

- Far row (z = -27, facing the island): `Nature` (x = -16), `Terrain` (x = 6, unchanged) and `City` (x = 24). City
  is in the corner nearest `[City] Causeway East`, so its pad starts the walk to the city: north to the far edge,
  then east onto the causeway.
- `Items` (x = 6, z = -9): the middle of the floor, 18 m south of Terrain.
- `Swim` (near left corner): the pad and basin stay where they were. A 3 m deck (`[Swim] Deck north`, `[Swim] Deck
  west`, `[Swim] Deck south`) now runs round the basin's three walls, flush with the floor, the south deck up to the
  near edge, where the Rendering floor starts. The basin now lies inside the World floor instead of hanging off its
  edge.

Every pad is now at least 6 m clear of every other pad (the known-clash list is empty). Every World footprint is 6 m
clear of every other area's footprint. `CITY_CENTER` and the City focus view did not change (the view is built from
`CITY_CENTER` alone).

## Setup

1. Create a fresh sample: **File > New Project > Feature Showcase** (or `skate sample feature-showcase --dir C:\temp\smp49`).
2. Open the `FeatureShowcase` scene and press **Play** (editor), or pack and run the game.

## Steps

1. The start view: on the grey floor's far row, left to right, the Nature pool, the Terrain hills (the yellow ball
   rolls off the mound) and the empty City pad near the right corner. In the middle of the floor, the Items mannequin,
   chest and player. The rest of the floor is bare. At the floor's near left corner, the Swim basin, now framed by
   grey deck on its west, north and south sides.
2. In the legend, click **Nature**, **Terrain**, **Items** and **Swim** in turn: each flies to its own area, whole,
   with bare floor round it and no other area's objects in the frame. Before, Nature, City, Terrain and Items sat
   4 to 7 m apart on one row.
3. Click **City**: the view flies to the whole generated city behind the island, as before.
4. **Nature**: within a few seconds of Play the crates, ball and log drop into the pool and float, the lighter ones
   higher.
5. **Items**: press **T** near `[Items] Player`, walk onto the hat pickup and press **F**, walk into the glasses, press
   **B**: the equip screen opens, as before.
6. **Swim deck**: with the free camera (or the Walker), go to the basin. The deck is the same grey as the floor and at
   the same height. There is no gap or step between the deck and the floor, the deck and the basin walls, or the
   south deck and the Rendering floor.
7. **Swim** (optional, long walk): take control of `[Surfaces] Skater` (**T**), walk north onto the grey floor and west
   to the basin, then walk off the deck into the water: the skater swims. **Space** at the east edge climbs out.
8. Open the map (**Map** button under the minimap): the World pads show on the grey floor and the whole map fits.

## What the tests cover

- `ShowcaseLayoutTest`: no two pads closer than 6 m (no known clashes left). The World zone holds exactly its five
  areas, each footprint 6 m clear of every other area's, every pad on the grey floor, and every footprint but Swim's
  (its basin is past the edge) inside it. The City pad is the World pad nearest Causeway East's start, at the far
  edge, with no footprint between it and the causeway.
- `FeatureShowcaseSwimTest`: the deck is flush with the floor and as thick, meets the north, west and south basin
  walls, reaches the floor's west edge and its near edge, lies inside the Swim footprint and overlaps no zone floor.
  The basin tests are unchanged.
- Scenarios (`skate test <project>`): `nature` and `items` check the same objects at their moved positions, and `swim`
  also checks `[Swim] Deck west`. 33 of 33 area scenarios pass.
- `shots/overview` and `shots/surfaces` were re-baselined: the overview shows the World far row and Items in the
  middle of the grey floor, and the deck west of the basin. On the Surfaces skater camera's horizon, the World pads
  moved.

## Known

- Swimming is done by the Surfaces skater (Physics zone), about 90 m from the basin. The design note keeps Swim in
  the World zone; giving the Swim area a swimmer of its own would be a separate task.
- The legend's area texts still name the old rows ("far row", "left of Surfaces"). The overlay slice (zone-grouped
  legend) rewrites them.
- Not run by the agent: step 7's climb-out with a gamepad.
