# TLG-25 test steps: Feature Showcase pool audio (AUD-15) and the MainScene clothing remap (ANI-19)

Item 1 of TLG-25: the Showcase pool's own water sounds (use headphones or speakers). Item 6: the clothing remap demo
in MainScene, at the end of this file.

The listener is the scene's `Camera` object. It starts at the overview, about 88 m from the pool: too far for the
splashes (heard up to 40 m) and the loop (heard up to 30 m from the edge). Step 2 moves it next to the pool first.

## Automated
1. `tools/herdr/build.sh test --tests "com.pafoid.skate.game.samples.*"`
   Expected: PASSED, including `FeatureShowcasePoolAudioTest` (the saved pool's own clips resolve to the bundled files;
   the ambience loops near the edge, fades and stops past 30 m; a crate landing plays one of the pool's splashes) and
   `FeatureShowcaseSmokeTest.Showcase_Nature_EveryPropLandingInThePoolFiresWaterEntered` (the three crates, the ball
   and the log each trigger the splash event with real physics).

## Manual (editor)
1. File > New Project, template **Feature Showcase**. Select `[Nature] Pool` in the hierarchy.
   Expected: Properties > `WaterComponent` > **Audio** shows, under **Ambience**, **Custom** ticked for
   **Ambience Clip** (`water_ambience_loop.wav`) and **Ambience Volume** (0.5), and under **Splash**, **Splash Clips**
   ticked with 3 clips. The other values are unticked and show their engine defaults.
2. Select `Camera` and set its Transform position to (-14, 6, -15): 9 m south of the pool, 4.5 m above the water.
   The view may point past the pool; this step is about sound. Press Play.
   Expected: in the first second, splashes as the three crates, the ball and the log fall in (some may overlap),
   then a steady water loop.
3. Still in Play, click **Overview** in the overlay legend. Expected: the loop fades out and is silent by the time
   the camera arrives. Click **Nature**. Expected: the loop comes back as the camera reaches the pool.
4. Stop. Expected: all water sounds stop; the pool is silent in edit mode.
5. On `[Nature] Pool`, tick **Custom** for **Ambience Heard Up To** and set it to 120. Play, then click **Overview**.
   Expected: the loop is still heard, faintly, from the overview. Stop and untick **Custom** to put it back.

## Manual (export)
1. Set `Camera` as in step 2, export the project (File > Export) and run the exported game.
   Expected: steps 2 and 3 sound the same: the `engine:` water clips are packed with the game.

# Item 6: clothing remap in MainScene (ANI-19, GPL-28)

The Skate template's `Skater` wears the bundled skinned jacket (`skate.jacket`, slot `TORSO`) with the hat and the
glasses. The jacket is its own skinned model; `AppearanceSystem` remaps its joints onto the skater's skeleton by bone
name (ANI-19), so it follows every animation, and hides the body's torso and arms under it.

## Automated
1. `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.SkateGameTemplate*"`
   Expected: PASSED, including `SkateGameTemplateJacketTest` (the real MainScene's skater has the jacket on TORSO
   with the hat and glasses; on the real James skeleton, the jacket is skinned by the skater's palette, every weighted
   joint names one of the skater's bones, and the body's torso is hidden).

## Manual (editor)
1. File > New Project, template **Skate Game**. Select `Skater` in the hierarchy.
   Expected: Properties > **Equipment** > **Equipped** shows the **TORSO** slot set to the jacket (`skate.jacket`),
   **HEAD** to the hat and **EYES** to the glasses.
2. Press Play. Expected: the skater wears an orange jacket over the torso and arms, with the hat and glasses; no
   skin pokes through the jacket's chest or back.
3. Push and ride, ollie, and step off the board and walk. Expected: the jacket's sleeves and body follow the arms and
   spine through every animation; nothing stays behind in the bind pose and nothing stretches toward the origin.
4. Stop. On `Skater`, set the **TORSO** slot to **Nothing** and Play again. Expected: no jacket, and the skater's own
   torso and arms show again. Undo (Ctrl+Z) to put the jacket back.
