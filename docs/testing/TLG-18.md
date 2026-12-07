# TLG-18: Showcase Terrain island

Where: **Feature Showcase**, `Terrain` area. The island sits just behind the floor's far edge, behind the `Terrain` pad.

Setup: open (or create) a project with the Feature Showcase and open the `FeatureShowcase` scene.

## In the editor

1. In the Hierarchy, select `[Terrain] Island` and press **F** to frame it.
   - Expected: a 96 m island behind the floor, with a sandy beach at the edges, grass with grey rocks in the middle, and a rocky peak.
2. Look at the island's left-front side (the side facing the floor, to the left).
   - Expected: a flat, level pad about 3 m up, with a light wood kicker (`[Terrain] Island Ramp`) standing on it. The kicker does not float above the ground and does not sink into it.
3. With the island selected, press **Reroll Seed** in Properties.
   - Expected: after a moment the island takes a new shape (hills and rocks move), and **Seed Offset** goes up by 1. The pad and the kicker stay where they are, still flat and level.
4. Set **Seed Offset** back to the value it had before step 3.
   - Expected: the island returns to exactly the shape it had in step 1.

## In Play and in an export

5. Press **Play** and click **Terrain** in the legend (top left).
   - Expected: the camera flies to the Terrain pad. The near side of the island (beach and grass) fills the background behind it; the kicker is further back, out of this view.
6. Click **Reroll island** (top right, under the "Project action showcase.ping" line) two or three times, waiting a second between clicks.
   - Expected: each click gives the island a new shape behind the pad. Nothing else in the scene changes.
7. Export the project (**File > Export Project**, defaults) and run the exported game, then repeat steps 5 and 6.
   - Expected: the same island behind the Terrain pad, and **Reroll island** changes its shape the same way.
