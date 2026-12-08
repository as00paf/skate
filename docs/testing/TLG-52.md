# TLG-52: the Big Island sample has a sea (REN-39 acceptance)

What changed:

- New **Big Island** projects have an **`Ocean`** object.
  - Its Ocean component sets the sea at **level 0**, with Shore Mask **`Auto`**.
  - The shore follows the largest terrain in the scene, the island.
  - Only low ground connected to the open sea is flooded. Ground below sea level behind a beach stays dry: the island
    has some west of the plateau.
- The camera's **Far Plane** is now **4000** (it was 1000), so the sea and the coast (about 1.6 km from the plateau)
  show.
- Existing Big Island projects keep their scene; only new projects get the sea.

## Steps

1. Run `.\gradlew.bat run` and use **File > New Project** with the **Big Island** template. Open the `BigIsland` scene.
   - Expected: the Outliner has an **`Ocean`** object.
   - Expected: its Ocean component reads Sea Level 0 and Shore Mask `Auto`.
   - Expected: the `Camera` object's Camera component reads Far Plane 4000.
2. Look from the start view, and fly the editor camera up to about 300 m.
   - Expected: the sea surrounds the island and goes on to the horizon.
   - Expected: the coastline follows the island's beaches, with a band of foam along it. There is no water over the
     plateau, the park or the hills.
3. Press **Play**. Hold **Shift** and fly west (left of the start view) with **W/A/S/D** and **E** up, about 1.6 km to
   the coast.
   - Expected: the sea starts at the beach.
   - Expected: the waves flatten and break into foam close to the shore.
   - Expected: the low ground just inland of the beach is dry, with no sea showing through it.
4. Fly down under the sea, away from the island, and look up.
   - Expected: the view is ocean blue, with a bright window of sky overhead (REN-39 part A).
5. Fly back to the plateau. Break a crate (**B**) and throw one (**T**), then press **Stop**.
   - Expected: everything works as before (TLG-20). The **Terrain streaming** panel still shows.

## Automated

- `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.BigIslandOceanTest"` builds the island and the sea's
  shore mask as in Play. It checks that:
  - the scene has one ocean at level 0 with the Auto shore, and that its shore follows the island;
  - the plateau and the six park pieces are dry, and the sea goes on past the island;
  - in each direction from the plateau, a walk reaches a coast over ground below level 0, with sea past it and dry
    land behind it;
  - every sea cell lies over ground below sea level.
- `tools/herdr/build.sh test --module tools:cli` runs `SampleTemplatesTest.BigIsland_*`. It checks that the generated
  project, saved to disk and loaded back, keeps the ocean (level 0, Auto) and the 4 km far plane, and that it runs
  headless.
