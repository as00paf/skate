# GPL-63: the exported game applies the project's LOD settings

REN-53 added **LOD Error Scale** and **LOD Bias** to **Project Settings › Graphics**. Until now only the editor used
them; the exported game always used the quality tier's values. The game now applies the project's values at start-up,
clamped as the editor clamps them. A row left on "(from quality)" follows the game's graphics quality (Low: scale 2;
Medium and High: 1; Ultra: 0.75; bias 0 for all), including a quality the player picks in `game.settings.json`.

## Steps

1. Open a project with a large terrain (water too if you have one). On the scene's Environment, tick
   **Streaming Stats**.
2. In **Project Settings › Graphics**, set **LOD Error Scale** to 3 and **LOD Bias** to +2. Save the project.
3. Export the game and run the exported game. Look across the terrain from high up.
   - Expected: distant terrain and water are as coarse as in the editor with the same values, and `triangles` in the
     Streaming Stats panel is about the same as in the editor.
4. Back in the editor, click **↺** on both rows (back to "(from quality)"), save, export again and run it.
   - Expected: the terrain has its normal detail again (the quality tier's values).

Headless tests: `GameStartupTest` (`applyLod_UsesTheProjectsLodValues`,
`applyLod_WithoutProjectValues_FollowsTheQualityTier`).
