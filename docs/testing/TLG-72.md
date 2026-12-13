# TLG-72: the showcase island's shelf slopes into deep water before the terrain edge

What changed:

- The Feature Showcase island (`[Terrain] Island`, the `SHOWCASE_ISLAND` recipe) used to keep a flat floor 0.6 m under
  the sea (-1.6 m) all the way to its square edge. The sea draws surf wherever it is shallower than its shoaling depth
  (8 m), so the whole square foamed and its edge showed against the open sea.
- The recipe now has two more **Falloff** steps after the island's own falloff:
  - **Shelf**: from 85% of the half size to the edge, it slopes the floor down to -10 m. Past the beaches the water gets
    deeper than 8 m within a few metres, so the surf is a band along the beaches.
  - **Drop-off**: from 95% of the half size to the edge, it drops the floor to -33 m. That is four times the ocean's
    absorption distance (8 m), so the sea floor does not show through the water at the terrain's square edge.
  - The last **Clamp** now starts at -1.65 (-33 m) instead of -0.08.
- The beaches, the dry middle, and the ramp's pad at (-18, 10) stay where they were.
- Existing showcase projects keep their saved scene and their old shelf. Only new projects get the new one, or an island
  where you pick the **Showcase Island** preset in the Terrain inspector and press **Apply**.

## Steps

1. Run `.\gradlew.bat run` and use **File > New Project** with the **Feature Showcase** template. Open the
   `FeatureShowcase` scene.
2. Select **`[Terrain] Island`** in the Outliner and open its Terrain inspector's recipe steps.
   - Expected, in order: Domain Warp, Noise "hills", Noise "peak", then three Falloff steps:
     - Falloff 0.35 → 0.95, floor -0.08;
     - Falloff 0.85 → 1, floor -0.5;
     - Falloff 0.95 → 1, floor -1.65.
   - Expected: last comes a Clamp from -1.65 to 1.
3. Fly the editor camera high above the island at (0, 0, -84), about 120 m up, and look straight down.
   - Expected: a white band of surf runs along the sandy beaches, a few metres wide, all around the island.
   - Expected: past the surf the water is the same dark blue as the open sea. No square, foamy or lighter, outlines
     the 96 m terrain, and no square corner shows.
4. Lower the camera to about 20 m up, just off the island's left side (x about -60), and look toward the island.
   - Expected: the surf hugs the beaches.
   - Expected: no straight edge or corner of foam or sea floor shows in the water between the camera and the island.
5. Press **Play** and click **Reroll island** (top right) two or three times, waiting a second between clicks.
   - Expected: each reroll gives a new coastline. The surf stays a band along the new beaches, and the square edge
     stays invisible.
   - Expected: the ramp's pad on the left of the island stays dry.
6. Click **Cycle wind** (top right) until the storm.
   - Expected: the waves grow, but the foam still only lines the beaches; the open water past it has no square outline.
7. Stop Play.

## Automated tests

- `FeatureShowcaseIslandShelfTest`, run with `tools/herdr/build.sh test --tests "com.pafoid.skate.game.samples.FeatureShowcaseIslandShelfTest"`.
  It uses three project seeds and four rerolls each, and checks that:
  - every sample along the terrain border is at least 8 m under the sea;
  - along 72 rays from the middle, the shallow band past each coast is 1 to 12 m wide;
  - the coastlines move less than 1 m from the old recipe's, and the pad keeps its height;
  - the drop-off is at least four ocean absorption distances deep.
- `FeatureShowcaseShelfGpuTest`, run with `tools/herdr/build.sh gpu --tests "com.pafoid.skate.game.samples.FeatureShowcaseShelfGpuTest"`.
  It renders the real showcase from 150 m above, with the old flat shelf and with the new one, and writes
  `build/showcase-shelf/flat.png` and `build/showcase-shelf/sloped.png`. It checks that:
  - the mean colour step between the water 2 m inside and 2 m outside the terrain edge falls from 32.5 (flat) to 1.0
    (sloped);
  - the water 1 m off the beaches is clearly brighter than the open sea (surf luma 158.6 against 68.5).
- `FeatureShowcaseOceanTest` still passes: the edge is sea, the pad and the middle are dry, and every direction reaches
  a coast.
