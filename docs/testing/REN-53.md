# REN-53: terrain and water LOD in Project Settings

**Project Settings › Graphics** has two new rows under **Shadow Quality**. They edit REN-76's `LodSettings`. The lead's decision on the design note dropped the per-model part, since models have no mesh LODs.

- **LOD Error Scale**: how fast terrain and water lose detail with distance. Above 1 is coarser and faster; below 1 keeps detail further away.
- **LOD Bias**: moves every terrain and water chunk that many detail levels coarser (+) or finer (-).

Both follow the **Graphics Quality** until you change them:

| Quality | Scale | Bias |
|---|---|---|
| Low | 2 | 0 |
| Medium, High | 1 | 0 |
| Ultra | 0.75 | 0 |

Values are saved in the `.skateproject`.

## Steps

1. Open a scene with a large terrain, and water if you have one. On the scene's Environment, tick **Streaming Stats**: the panel at the top-left of the game view shows `triangles N`. Put the camera high, looking across the terrain.
2. Open **Project Settings › Graphics**.
   - **LOD Error Scale** reads `1.00  (from quality)` and **LOD Bias** reads `+0  (from quality)` at High quality.
   - Hover the **(?)** of each row for its explanation.
3. Set **Graphics Quality** to **Low**: the scale reads `2.00  (from quality)`, and `triangles` drops. Set it back to **High**.
4. Drag **LOD Error Scale** to 3 and release.
   - `triangles` drops clearly, and distant terrain and water look coarser.
   - The value no longer says "(from quality)".
   - **Command History** shows one **Set LOD** entry for the whole drag.
5. Press **Ctrl+Z**: back to `1.00  (from quality)`. Press **Ctrl+Y**: 3 again.
6. Drag **LOD Bias** to +2: everything coarser. Drag it to -1: finer close by. It stays between -2 and +4.
7. Click the **↺** button of each row: it goes back to "(from quality)" (undoable too).
8. Set a scale of 1.5 and a bias of +1, then save the project (Ctrl+S) and reopen it. Both values are kept, and the terrain looks the same as before reopening.
9. Narrow the Project Settings window and switch to French: the rows fit, with their labels above the field when it is very narrow.

**Exported game:** the game does not apply these values yet. That is a one-line change in `GameMain` (skate-gameplay), requested separately. Until then, the exported game uses the quality tier's values.

## Covered by tests

`ProjectLodSettingsTest`:
- the overrides apply at once, and undo goes back to the tier's values (Low);
- values are clamped, and setting the same value again is not a new step;
- the values survive a save and reload of the project file, and an older project without them follows the quality;
- the real `ProjectActionHandler` makes one undo step;
- EN and FR strings exist.
