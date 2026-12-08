# TLG-50: the Showcase city's flat layers no longer z-fight (EDT-161)

The Feature Showcase's City area shows the bundled MACBA tile at 1/40. The OSM generator stacks the city's flat
surfaces: ground, then grass, water and plazas, then paths, then roads. They used to be 2 cm apart in the city's own
metres, which is 0.5 mm on the diorama: from the overview camera, roads, paths, plazas, grass and water flickered into
each other.

The template now generates the city with `CityOptions.layerStep = 0.8` (`FeatureShowcase.CITY_LAYER_STEP`). That is
2 cm per layer in the world (`CITY_LAYER_GAP`): a road stands 6 cm above the ground on the diorama. Buildings and
colliders do not move.

Only **new** showcase projects get it. An existing project keeps its city until it is regenerated (rule 8).

## Steps

1. `.\gradlew.bat run`, then **File > New Project** with the **Feature Showcase** template.
2. Open the `FeatureShowcase` scene and look at the City area (far row) from the default overview camera, then orbit
   the editor camera slowly around it.
   - Expected: roads, paths, plazas, grass and the water stay solid. No stripes or flicker where they overlap or meet.
3. Press **Play** and click the **City** legend button, then look at the city from close up.
   - Expected: the same. Roads sit slightly above the plazas and the ground, and nothing flickers.

## Automated

`.\gradlew.bat :test --tests "com.pafoid.skate.game.samples.*"`:

- `FeatureShowcaseCityLayersTest`: the MACBA tile, built with the template's options, has every flat layer exactly
  2 cm in the world above the one below it at `CITY_SCALE`. The ground stays at 0.
- `FeatureShowcaseSmokeTest.Showcase_City_HoldsTheGeneratedCityPrefabAndShowsItsAttribution`: the created project's
  city snapshot records the 0.8 step.

Vulkan parity of the showcase nature and terrain views is checked by VK-16 (skate-vulkan).
