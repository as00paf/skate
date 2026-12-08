# TLG-53: the Feature Showcase has a sea (REN-39, ECS-45)

What changed:

- New **Feature Showcase** projects have **`[Terrain] Sea`**, an object with an **Ocean** component:
  - Sea Level **-1** (1 m below the floor's top), with Shore Mask **`Auto`**.
  - The shore follows the largest terrain, the 96 m island behind the floor. Its edge is flooded and its beaches rise
    out of the water.
  - The floor stands above the sea like a pier.
- The sea's waves are a quarter of the ocean swell and wind-driven. They are flat when the wind is calm and grow with
  the overlay's **Cycle wind** button. Even in the storm the crests stay under the floor.
- The Terrain legend button now reads **Terrain: far row (hills, rocks, ball; island in the sea)**.
- `ShowcaseCoverageTest` no longer exempts the Ocean component.
- Existing showcase projects keep their scene; only new projects get the sea.

## Steps

1. Run `.\gradlew.bat run` and use **File > New Project** with the **Feature Showcase** template. Open the
   `FeatureShowcase` scene.
   - Expected: the Outliner has **`[Terrain] Sea`**.
   - Expected: its Ocean component reads Sea Level -1, Shore Mask `Auto` and Wind Driven Waves on.
2. Fly the editor camera behind the floor's back edge, over the island at (0, 0, -84), about 30 m up.
   - Expected: the sea surrounds the island and goes on to the horizon.
   - Expected: the island's edge is under water, with a band of foam along its sandy beaches. The pad and the ramp
     (left side of the island) are dry.
   - Expected: the grey floor stands about 1 m above the water on every side, and no water shows on the floor or on
     the area pads.
3. Press **Play** and click the **Terrain** legend button (top left).
   - Expected: the button reads **Terrain: far row (hills, rocks, ball; island in the sea)**.
   - Expected: the sea is calm, with small or no waves.
4. Click **Cycle wind** (top right) until the storm, then fly back over the floor's back edge.
   - Expected: the waves grow at each step. In the storm the sea is rough, but the water never comes over the floor.
5. Click **Reroll island**.
   - Expected: the island changes shape, and the coastline and foam follow the new beaches. The pad and the ramp stay
     dry.
6. Press **Stop**.
   - Expected: the wind and the island are back as they started.

## Automated

- `tools/herdr/build.sh test --tests "com.pafoid.skate.game.samples.FeatureShowcaseOceanTest"` builds the island and
  the sea's shore mask as in Play. It checks that:
  - the scene has one sea, with an Auto shore that follows the island, 1 m below the floor's top;
  - in the storm, the highest crest stays at least 0.2 m below the floor's top, and calm waves are smaller;
  - the island's pad and middle are dry, and its four edges lie below sea level and are sea;
  - in each direction from the island's middle, a walk reaches a coast, with sea past it and dry land before it.
- `ShowcaseCoverageTest` passes without the Ocean exemption.
- `FeatureShowcaseSmokeTest.Showcase_Coverage_NewDemosLoadFromTheSavedScene` checks that, after a save and a load, the
  sea keeps its level, its Auto shore and its waves.
