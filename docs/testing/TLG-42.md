# TLG-42 test steps: Feature Showcase City area

## Automated
1. `tools/herdr/build.sh test --tests "com.pafoid.skate.game.samples.*"`
   Expected: PASSED, including `FeatureShowcaseSmokeTest.Showcase_City_HoldsTheGeneratedCityPrefabAndShowsItsAttribution`
   (the city is an instance of the prefab generated into the new project, on its plinth at 1:40, and the overlay label
   shows the ODbL notice) and `FeatureShowcaseTest` (the City pad, its legend button and map pad).
2. `tools/herdr/build.sh test --module tools:cli`
   Expected: PASSED, including `SampleExportTest` (the showcase with its city saves no machine paths and exports).

## Manual (editor)
1. Turn the network off. File > New Project, template **Feature Showcase**.
   Expected: the project is created (a few seconds longer than before: the city is generated); `Assets/Prefabs/`
   has `macba_barcelona.prefab` and `Assets/Models/macba_barcelona/` has its chunk models.
2. In the scene, look at the far row between the pool (Nature) and the Terrain mound: a dark plinth with a small city
   on it, `[City] OSM City` in the Hierarchy: streets, squares and buildings of various heights around the MACBA.

3. Press Play. Expected: the bottom centre of the screen reads
   `City map data (MACBA, Barcelona): © OpenStreetMap contributors, ODbL 1.0`. The legend has a **City** button; it
   flies the camera to the plinth. The map (the Map button) shows a City pad.
4. Solid city (TLG-43, after PHY-49): before Play, select `[Terrain] Ball` (the yellow ball on the Terrain pad) and
   set its Transform position to X -3.9, Y 3, Z -27 (above the middle of the city). Press Play: the ball drops and
   stops on a roof or in a street of the city, never sinking into the buildings or through to the plinth. Stop, then
   Ctrl+Z (or don't save) to put the ball back.

## Manual (export)
1. Export the project and run the game. Expected: the city and the notice show as in step 3, and the export folder's
   `CREDITS.txt` names OpenStreetMap contributors under ODbL 1.0.
