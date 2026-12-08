# TLG-51: the Showcase city's ground no longer z-fights with its plinth

The City area's city stood with its ground (local height 0) exactly on the top of `[City] Plinth` (0.20 m), so the
two faces flickered into each other. The city is now placed at `CITY_Y` = 0.22 m. Its ground is one city layer gap
(2 cm, `CITY_LAYER_GAP`, as between the city's own layers since TLG-50) above the plinth's top. Buildings, roads and
colliders move up with it.

Only **new** showcase projects get it. An existing project keeps its scene (rule 8).

## Steps

1. `.\gradlew.bat run`, then **File > New Project** with the **Feature Showcase** template. Open the
   `FeatureShowcase` scene.
2. Look at the City area from the overview camera, then orbit the editor camera low around the plinth's edge.
   - Expected: the city's ground is solid. The plinth's dark top does not flicker through it. From the side, a thin
     2 cm step separates the ground from the plinth's top.
3. Select `[City] OSM City`.
   - Expected: its Transform shows Y 0.22 (scale 0.025).

## Automated

`.\gradlew.bat :test --tests "com.pafoid.skate.game.samples.*"`:

- `FeatureShowcaseCityLayersTest`: the lowest face of the MACBA city, placed as the showcase places it, is exactly
  `CITY_LAYER_GAP` above the plinth's top.
- `FeatureShowcaseSmokeTest.Showcase_City_HoldsTheGeneratedCityPrefabAndShowsItsAttribution`: the created project's
  city keeps that height after the scene is saved and loaded, and rays still land on its colliders.
