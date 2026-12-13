# TLG-67: Big Island, a believable island

The Big Island template now builds its own terrain (`BigIslandTemplate.terrain()`): a lobed island about 3 km across
with sandy beaches, green lowland, and ridged mountains (up to about 180 m) in the middle. The skatepark plateau sits
on a coastal plain 1 km south of the centre (`z = 1000`), so the start view looks over green ground at the mountains,
with sky above them. The island's shape changes with each project's seed, but every seed keeps this layout.

Known, not part of this task: the HUD shows `!!bigisland.crosshair!!` and similar keys instead of text (project
strings are not loaded yet, GUI-33), and the sea may show streaks or a foam line (render fixes in REN-84).

## Steps

1. Start the editor. **File > New Project**, choose the **Big Island** template, give it any name and folder, and
   create it. The `BigIsland` scene opens.
2. In the game view (the start camera), check:
   - the skatepark pieces stand on a flat terrace in the middle of the view, a few metres above the plain around it;
   - the ground around them is green and fairly flat (no hills higher than about 20 m close to the park);
   - the mountains are in the distance, behind the park, and the sky shows above them.
3. Press **Play**. Hold the right mouse button and drag to look around; fly with **W A S D**, **E** up, **Q**
   down, **Shift** for 60 m/s.
4. Turn around (look toward +Z, away from the mountains): the plain runs down to a sand beach and the sea, a few
   hundred metres away.
5. Fly up (hold **E** with **Shift**) to about 1000 m and look toward the island's centre. Check:
   - the whole island is one piece of land surrounded by sea, with an irregular (not circular) coastline;
   - a sand strip runs along the coast;
   - the lowland is green; grey rock is only on the mountains in the middle, with snow on the highest peaks (if
     any rise above 150 m).
6. Fly to the mountains: slopes are grey rock where steep, green in the valleys and on gentle slopes.
7. Stop Play. Create a second Big Island project (step 1) and repeat step 5: the island has a different outline but
   the same layout (mountains in the middle, plateau on the southern coastal plain).

## Automated checks

- `BigIslandTerrainShapeTest`: over eight seeds, one island with a closed coastline, heights from -54 m to 180 m,
  mountains above 100 m at least 500 m from the plateau, ground within 350 m of the plateau below 70 m, mostly grass,
  under 30 % rock, beaches. Maps in `build/bigisland-shape/seed-<n>.png`.
- `BigIslandScreenshotGpuTest` (GPU): renders a new Big Island project from the start view, the park, above, from
  the sea and at the mountains into `build/bigisland-gpu/<view>.png`; the start view's top is sky, and the start,
  park and overview frames show mostly green ground.
