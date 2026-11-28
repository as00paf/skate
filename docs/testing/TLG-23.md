# TLG-23 test steps: Feature Showcase and MainScene demos (rounds 38-39)

## Automated
1. `cmd.exe /c gradlew.bat :test --tests "com.pafoid.skate.game.samples.*"`
   Expected: PASSED, including `FeatureShowcaseTest` (terrain area, first-person camera) and
   `FeatureShowcaseSmokeTest.Showcase_Terrain_StreamsRocksAndABallLandsOnTheMound`.
2. `cmd.exe /c gradlew.bat :test --tests "*ProjectLifecycleEndToEndTest"` Expected: PASSED.

## Manual (editor)
1. File > New Project, template **Feature Showcase**. Click **Terrain** in the legend (Play) or fly to the far row,
   right of the pool. Expected: a small grassy mound with small grey rocks on it, in the editor and in Play.
2. Play. Expected: the yellow `[Terrain] Ball` lands on the mound (it does not fall through to the floor) and rolls off.
3. Select `[Terrain] Ball` > `StreamingFocus` > `radiusScale`. Expected: the slider stops at 0.1 and 10 (ECS-29).
4. Select `[Camera] FirstPerson`, make it the Game Viewport camera, change `eyeHeight` and `pitch` (edit mode and Play).
   Expected: the view moves on the next frame (ECS-21).
5. Nature: the pool, the three crates, the ball and the log are there; in Play they float. **Cycle wind** steps
   calm, breeze, storm and the ripples change (the scene starts at a 3 m/s breeze).
6. New Project, template **Skate Game** (MainScene), Play. Expected: the skater wears the hat and glasses (GPL-27).

## Not covered here
- Water audio fields on the pool (item 1): set by AUD-15 itself in `FeatureShowcase.nature()`.
- Clothing remap (item 6): ANI-19 is a pure function; skinned items are not shown until GPL-24f.
