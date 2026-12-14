# TLG-66: the showcase city is full size, behind the island, textured and reachable

What changed:

- The Feature Showcase's OSM city (`[City] OSM City`, the MACBA tile of Barcelona) used to stand at 1:40 on a 7 x 8 m
  plinth on the `City` pad. At that scale the generator's textures (1 m tiles) shrank to 2.5 cm and read as flat colour.
- It is now full size (1:1, about 284 x 267 m, buildings up to 30 m) and stands behind the island, right of centre in
  the overview's background, around (138, 0, -305).
- The plinth is gone. The `City` pad on the floor stays as the starting point and the legend's **City** button still
  frames it.
- New ground leads there, all level with the floor (y = 0):
  - `[City] Causeway East`: from the floor's back-right corner (x = 30, z = -34 to -26) east to x = 60.
  - `[City] Causeway North`: 8 m wide, along the island's east side (x = 52 to 60) to z = -136.
  - `[City] Outskirts`: a grey apron 36 m deep and 330 m wide in front of the city. Buildings whose centre lies
    inside the tile stick out past its edge, and they stand on it.
- Textures: streets use the generator's asphalt, and walls, paths and squares its concrete. Roofs, grass and the open
  ground are plain colours, because the engine bundles no texture for them yet (reported to AST).
- Only new projects get this. An existing showcase project keeps its saved scene.

## Steps

1. Run `.\gradlew.bat run` and use **File > New Project** with the **Feature Showcase** template. Open the
   `FeatureShowcase` scene.
2. Look at the default editor view (the overview).
   - Expected: the island is in the middle behind the floor. Past it, at the top right, are the city's grey
     buildings, and a dark road (the north causeway) runs from the floor's back-right corner along the island's right
     side.
   - Expected: no city building stands on the floor or on the island.
3. In the Outliner, select **`[City] OSM City`**.
   - Expected: Transform scale is 1, 1, 1, and position is about (138, 0.02, -305.4).
   - Expected: **`[City] Plinth`** no longer exists. **`[City] Outskirts`**, **`[City] Causeway East`** and
     **`[City] Causeway North`** do.
4. Fly the editor camera to street level in the city, for example to (56, 2, -165) looking north (toward -Z).
   - Expected: the building walls show a fine concrete texture (faint blocks, not one flat grey), and any street (a dark strip) shows
     asphalt grain. The open ground and roofs are plain grey.
   - Expected: no flickering where the ground, squares, paths and roads overlap (they are stacked 2 cm apart).
5. Press **Play**. Walk with the showcase's player character: start on the `City` pad (far row, left of the Terrain
   pad), go to the floor's back edge, follow it right to the back-right corner, then take the causeway right and then
   north (away from the camera's start).
   - Expected: you never fall off. The causeways and outskirts are level with the floor, and the city's ground is
     2 cm higher, so the step is not noticeable.
   - Expected: at the end of the north causeway you cross the outskirts and walk at least 10 m onto the city's
     ground between buildings. Buildings are solid: you cannot walk through them.
6. Still in Play, drive the `Vehicle` area's car along the same route (off the floor's right edge near the back, then
   along the causeways).
   - Expected: the car drives onto the causeways and the outskirts without catching on an edge.
7. Look at the bottom centre of the overlay.
   - Expected: the map data notice `City map data (MACBA, Barcelona): © OpenStreetMap contributors, ODbL 1.0` is
     still shown.

## Known limits

- The minimap covers only the floor. In the city your marker stays at the map's edge.
- The city sits near the top edge of the overview, so only its front buildings show there. Fly the camera back or up
  to see all of it.

## Automated checks

- `FeatureShowcaseCityLayersTest`: the city is at 1:1 with 2 cm layers, and no city geometry reaches past the
  outskirts' near edge (so none is over the floor or the island). Every building past the tile's edge stands on the
  outskirts. The causeways join the floor, each other and the outskirts, and none of them overlaps the island.
- `FeatureShowcaseSmokeTest.Showcase_City_IsReachableOnFootFromTheCityPad`: on the real generated project, rays every
  0.5 m along the route find walkable ground at y = 0 (±0.15 m), and nothing blocks the route at 0.5 m or 1.7 m up,
  up to 10 m inside the city.
- `FeatureShowcaseCityGpuTest` (GPU): about 3.4% of the overview's pixels change when the city is hidden. At street
  level the city is about 8 times more detailed with its textures than with them removed. Writes
  `build/showcase-city/{overview,overview-without-city,street,street-untextured}.png`.
