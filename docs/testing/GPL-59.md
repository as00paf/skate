# GPL-59: walking feet sink on soft ground

A skater walking on sand, snow or mud now has its feet (and pelvis) go into the ground by the surface's **Sink Depth**,
scaled by the skater's **Surface Response > Sink Scale**. Only the feet and pelvis are lowered; the collider stays where
it was. On hard ground (concrete) nothing changes. On the board the feet stay locked to the deck, and the board sinks
instead (GPL-49, unchanged).

## Steps

1. Open the **Feature Showcase** sample and press **Play**.
2. Walk to the **Surfaces** area, go to `[Surfaces] Skater` and press **T** to take control of it. Stay on foot.
3. Walk onto the sand pit (the left-most ground).
   - Expected: the feet sink a few centimetres into the sand (about 4 cm) and come back up as you step out onto
     concrete. The change is eased, not instant.
4. Walk onto the snow slope.
   - Expected: the feet sink deeper than in the sand.
5. Get on the board (mount key) on the sand.
   - Expected: the feet stay on the deck; the board sits lower in the sand, as before.
6. In the skater's **Skate State** component, set **Surface Response > Sink Scale** to 0, then walk on the sand again.
   - Expected: the feet no longer sink.

Headless tests: `SkateSurfaceResponseTest` (`WalkingFeet_SinkOnSand_NotOnConcreteOrWhileMounted`,
`TheSkaterPrefabsView_CarriesItsFootIk`).
