# PHY-58: bodies float on the ocean (REN-29 task 20)

Physics now sees the scene's **Ocean** component: water queries, buoyancy and the water events (`WaterEntered`,
`WaterExited`, which play splashes) work on the sea as they do on bounded **Water**. The sea is where the ocean's
shore mask floods, so not on land or in dry inland basins. Inside a bounded water with **Cuts Ocean** only that water
counts.

## Steps

1. Open a scene with a terrain whose border dips below sea level. Add an object with an **Ocean** component (Sea
   Level above the low ground, Shore Mask Auto) and check that the sea shows along the coast.
2. Place three crates (RigidBody3D, Dynamic, mass about 400, Box Collider 0.5): one over open sea, one over land,
   and one over an inland basin below sea level that the ocean does not flood. Lift each 2 m above sea level.
3. Press Play. Expected:
   - the sea crate splashes in and floats about 40 % under, rocking with the waves and drifting with the
     ocean's **Current**;
   - the land crate lands on the terrain;
   - the basin crate lands on the basin floor, with no splash.
4. Add a **Water** object with Cuts Ocean ticked whose rectangle covers part of the sea, with its surface 1 m above
   sea level. Drop a crate in its rectangle. Expected: it floats at the Water's surface, not the sea's. Untick Cuts
   Ocean: where the two overlap, the bounded Water still wins (it is checked first).
5. In Play, untick the Ocean component. Expected: the floating crate sinks (falls) and no error appears.

## Covered headlessly

- `WaterQueriesTest`:
  - `ocean_IsWaterOverTheSea_WithItsFloorAndSettings_AndNoneOnLand`: surface, mask floor and density over the sea,
    none on land, open sea off the mask;
  - `ocean_IsCutOut_InsideABoundedWaterThatCutsIt`;
  - `ocean_WithoutATerrainOrMask_IsEverywhere_AndGoesWithItsComponent`.
- `PhysicsSystemWaterTest.runningScene_FloatsACrateOnTheOcean_NotOnLandNorInACutOut_AndPublishesWaterEvents`: a crate
  floats at the expected height on the sea; crates over land and in a cut-out fall; `WaterEntered` fires for the
  sea crate only, and `WaterExited` fires when the ocean is disabled.
