# TLG-48: a Foliage example in the Feature Showcase (REN-38)

The Feature Showcase's **Nature** area has a new object, **`[Nature] Grass (Foliage)`**. It is a strip of the
engine's built-in grass along the pool's front edge, the side nearest the overview camera. The strip sits between the
pool wall and the edge of the Nature pad. Its **Foliage** component:

- Area Size X 14, Area Size Z 1.4;
- placement **Flat**, on the floor;
- one layer of `engine:foliage/grass` with the default density.

The grass sways in the scene wind. `ShowcaseCoverageTest` no longer exempts Foliage: the showcase demos it.

Only **new** showcase projects get the grass. An existing project keeps its scene (rule 8).

## Steps

1. `.\gradlew.bat run`, then **File > New Project** with the **Feature Showcase** template. Open the
   `FeatureShowcase` scene.
2. Click **Nature: far row (pool, Cycle wind button)** in the overlay legend (top left).
   - Expected: a strip of green grass tufts runs along the front of the pool, from one end of the pad to the other.
     No tuft grows inside the pool wall, on the steps or in the water.
3. Select `[Nature] Grass (Foliage)` in the Hierarchy.
   - Expected: its **Foliage** component shows Area Size X 14, Area Size Z 1.4, Placement Flat and one grass layer.
     Clicking a grass tuft in the viewport selects the same object.
4. Press **Play**. In the overlay, click **Cycle wind** to step the wind (calm, breeze, storm).
   - Expected: the grass sways gently at the breeze setting and harder in the storm, and it settles when calm.
5. Change the grass object's **Seed Offset** to 1.
   - Expected: the tufts grow in other places. Set it back to 0 and the first layout comes back.
6. Press **Stop**.
   - Expected: the grass is as it was before Play.

## Automated

`.\gradlew.bat :test --tests "com.pafoid.skate.game.samples.*"`:

- `ShowcaseCoverageTest`: Foliage is covered by the showcase. It is no longer in the exemption list.
- `FeatureShowcaseTest` (the TLG-48 nature grass test):
  - flat placement with one built-in grass layer, on the floor's top;
  - inside the Nature pad and in front of the water;
  - no overlap with any static box (the pool walls and the steps).
- `FeatureShowcaseSmokeTest.Showcase_Coverage_NewDemosLoadFromTheSavedScene`: the grass keeps its Foliage component
  and size when a created project's scene is saved and loaded.
