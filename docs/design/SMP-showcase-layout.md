# Feature Showcase layout (SMP-43)

Status: approved. Open questions answered: flat world with zones, zone grouping as proposed, floor may grow to about 110 x 80 m, the lead signs off Vulkan parity re-baselining (each diff reported in the DONE line).

## Problem

`FeatureShowcase` places 29 areas on one 60 x 70 m floor (`FLOOR_CENTER` (0, -0.5, 1), `FLOOR_HALF` (30, 0.5, 35)). The areas compete:

- Pads are 6 x 5 m (some 3.5 x 4 or 3 x 2) on a 15 m grid in X (`-22, -7, 8, 22`) and `BACK = -12`, `MIDDLE = 2`, `FRONT = 14.5`, `FAR = -27`, `NEAR = 28.5` in Z. The pad is the only boundary; the objects of an area (cars, ragdolls, particles, shadows, the Walker's lane, the AI patrol) spill over it.
- A seventh strip of small "UI/service" pads (Co-op, Quests, Achievements, Currency, Stats, Online, Ratios, 3 x 2 m) sits at z = -19.5 between the Back row (z -17..-7) and the Far row (z -32..-22): 2.5 m gaps either side.
- `Weapons` (`WEAPONS_Z` = -5, 28 m long) sits 0.5 m from the Back row's pads and 0.5 m from the Middle row's (z -3..7). Its dummies and crates read as part of Shadows/Materials/Physics.
- Hand-tuned positions break the grid: `City` pad at x = -3.9, `Fog` at 24, `Prefabs` 15 m wide next to two 3.5 m pads, `Swim` at x = -27 outside the floor's left edge (-30) for its 10 x 11 m basin (`SWIM_MIN_X` -40).
- The city (`CITY_CENTER`, about (138, 0.02, -305)) is 284 x 267 m and reached by two causeways around the island (`ISLAND_CENTER` (0, 0, -84), half size 48). Its pad and its content are 300 m apart, so it needs its own camera rule (`cityFocusTarget`, 340 m back).
- The overlay (legend of 30 rows at 20 px, `LEGEND_ROW`, 810 px of 1080 at 1080p, plus minimap, toolbar, widget panel) already fills the screen; the overview shot (0, 40, 72) shows everything at once, so nothing is readable.
- Camera framing (`focusTarget`) derives from `area.size` alone: distance = max(1.7 x sizeX, 2.6 x sizeZ) + 3, so objects outside the pad are cropped or overlap the next area's.

## Goals

1. One area, one zone: nothing of area A is inside the focus frame of area B.
2. Same visual weight: every focus frame shows the whole area, and only that area.
3. Stable names and coordinates for scenarios and tests (move by a table, not by edits spread over 3000 lines).
4. Add an area without moving the others.

## Proposed layout

Keep the single flat world (no extra scenes, no loading, the Walker still walks everywhere) but group areas into **themed zones**, each a rectangular district with a 10 m street between districts and 6 m between pads in a district:

| Zone | Areas | Why together |
|---|---|---|
| Rendering | Lights, Shadows, Materials, Particles, Fog, PostFX | Look-at-it features; share the sun/environment, no gameplay |
| Physics | Physics, Joints, Vehicle, Destruction, Surfaces | Dynamic bodies, need free room around the pad |
| World | Nature, Terrain, Swim, City (Outskirts), Items | Big, land-bound content; Swim and City get their real footprint |
| Characters | Animation, AI, Prefabs, Weapons | Walker-driven, need lanes |
| Systems | Audio, Netcode, Online, Co-op, Ratios, Achievements, Stats, Quests, Currency | Small panel-like pads; the service strip becomes a compact row of equal 6 x 4 m pads |

Rules:

- **Pad size by footprint**, not by guess: each `Area` declares a `footprint` (the bounding box of all its objects, incl. ranges like Weapons' 28 m lane), the pad is footprint + 1 m margin, and the layout adds 6 m clearance. A unit test asserts that no two pads' footprints+clearance overlap and that every object named `[Area] ...` lies inside its own footprint.
- **Zones are laid out on a 2D table** (`ShowcaseLayout`: zone origin + area offset in zone), replacing the scattered `BACK/MIDDLE/..._X/_Z` constants. `Area.center` stays the API (tests and docs read it); only its source changes.
- **Weapons** moves into the Characters zone as a lane along the zone's edge; it no longer sits between the Back and Middle rows.
- **Swim** moves inside the floor (floor grows to include its basin) instead of hanging off the left edge.
- **City** keeps its position (heavy, generated, causeway-tested); its pad and legend entry move to the World zone's edge facing the island, closest to `Causeway East`, so the walk from the pad to the city is short. Focus keeps `cityFocusTarget` but derives the eye from `CITY_CENTER` only (never from the pad; this is the SMP-39 fix: no pad-relative maths).
- **Floor** grows to fit: zone grid about 5 x 3 zones, about 110 x 80 m, one tinted district floor per zone (zone name, colour) instead of one grey floor, so zones read in the overview.
- **Camera**: `focusTarget` uses the footprint instead of the pad; the overview gets a second level: `Overview` (all zones, from above) and one `Zone` button per zone that frames the zone, so a user can zoom out to a district and down to an area.
- **Legend**: grouped by zone (5 collapsible headers, each with its areas) so 30 rows no longer fill the left edge; the minimap draws zone outlines.
- **Signage**: each area gets a floor label at its pad's near edge (same string key `showcase.area.<key>`); the legend remains the entry point.

## Tests that depend on positions

Rewrite their coordinates to read `FeatureShowcase.areas`/`Area.center`; do not hard-code the new numbers.

- `FeatureShowcaseSmokeTest`, `FeatureShowcasePlayTest`: area pads, legend buttons, focus targets, camera framing of every area.
- `FeatureShowcaseCityLayersTest`, `FeatureShowcaseCityGpuTest`, `FeatureShowcaseIslandShelfTest`: city, island, causeways, outskirts, `CITY_CENTER`. Unchanged while City stays put; the reachability test (`Showcase_City_IsReachableOnFootFromTheCityPad`) needs the new City pad position.
- `FeatureShowcaseSwimTest`, `FeatureShowcaseOceanTest`, `FeatureShowcasePoolAudioTest`, `AudioUnderwaterListenerTest`: basin bounds (`SWIM_MIN_X`..), pool and Nature position.
- `FeatureShowcaseAiTest`, `FeatureShowcaseCoopTest`, `FeatureShowcaseOnlineTest`, `FeatureShowcaseItemsTest`, `FeatureShowcaseDestructionTest`: per-area stations, patrol routes, nav bounds (the AI navigation box is area-local).
- GPU/capture tests that frame by absolute view: `ShowcaseParityViews` and the Vulkan parity tests (`FeatureShowcaseVulkanParityGpuTest`, `Vulkan*ParityGpuTest`), `ShowcaseTerrainGpuTest`, `SnowCoverGpuTest`, `SurfaceDebugViewGpuTest`, `TrailFieldGpuTest`, `LocalShadowGpuTest`, `ShadowMatrixBlockGpuTest`, `EnvironmentReflectionGpuTest`, `PostProcessSharpnessGpuTest`, `EngineLoopbackCameraTest`, `Capture*GpuTest`: camera eyes are literal; golden/parity images must be re-baselined with the lead's sign-off.
- Scenarios: `Scenarios/areas/*` and `entity.*` paths name `[Area] Area/[Area] <name>`; names stay, but scenario positions given as world coordinates need regenerating.
- Docs: `docs/samples.md` (layout paragraph, per-area "row" descriptions, `CITY_CENTER` figures), `docs/testing/*` that quote coordinates.

## Migration plan

Each slice leaves the build green and the showcase working.

1. **Layout table** (no moves): introduce `ShowcaseLayout` holding today's coordinates; `Area.center` reads it; all tests keep passing. Add the footprint and no-overlap tests (initially `@Disabled`/known-violation list to show today's clashes).
2. **Footprints**: record each area's footprint and make `focusTarget` use it; fix cropped focus frames. No position change.
3. **Systems zone**: re-lay the small pads (Co-op..Currency, Ratios, Online, Netcode, Audio); update their tests and docs.
4. **Characters zone**: Animation, AI, Prefabs, Weapons (nav grid and routes are area-local, so they move with the pad).
5. **Physics and Rendering zones**.
6. **World zone** (Nature, Terrain, Swim, Items, City pad); grow the floor; keep `CITY_CENTER`.
7. **Overlay**: zone-grouped legend, Zone buttons, minimap outlines, floor labels, zone floors; new strings in `game/showcase` (EN+FR).
8. **Baselines and docs**: re-baseline GPU/parity images, update `docs/samples.md`; enable the no-overlap test with an empty violation list.

Each slice is one SMP task; slices 3-6 are independent after 1-2.

## Slices

Slices 3-6 are independent once 1-2 are done; 7 needs 3-6; 8 is last.

| # | Slice | Owner | Depends on |
|---|---|---|---|
| 1 | `ShowcaseLayout` table with today's coordinates; `Area.center` reads it; footprint and no-overlap tests with a known-violation list | skate-samples | - |
| 2 | Per-area footprints; `focusTarget` uses them; fix cropped focus frames | skate-samples | 1 |
| 3 | Systems zone: Co-op, Quests, Achievements, Currency, Stats, Online, Ratios, Netcode, Audio; tests and docs | skate-samples | 2 |
| 4 | Characters zone: Animation, AI, Prefabs, Weapons; tests and docs | skate-samples | 2 |
| 5 | Physics zone (Physics, Joints, Vehicle, Destruction, Surfaces) and Rendering zone (Lights, Shadows, Materials, Particles, Fog, PostFX) | skate-samples | 2 |
| 6 | World zone: Nature, Terrain, Swim, Items, City pad; floor grows to about 110 x 80 m; `CITY_CENTER` unchanged; city focus from `CITY_CENTER` only | skate-samples | 2 |
| 7 | Overlay: zone-grouped legend, Zone buttons, minimap outlines, floor labels, zone floors; strings EN+FR in `game/showcase` | skate-samples (skate-gameui for legend widgets) | 3-6 |
| 8 | Re-baseline GPU and Vulkan parity images, update `docs/samples.md`, enable the no-overlap test with no violations | skate-samples (skate-vulkan reviews parity; the lead signs off each diff) | 7 |

**Slice 8 as done (SMP-51):** the no-overlap test ran with an empty violation list until QA-87 deleted it with the other layout tests. Measured once more on the scene of 2026-12-30: no two footprints overlap. Two gaps are under the 6 m clearance: Game UI to World text (5 m) and Animation to Prefabs (5.5 m). The test stays deleted: a pad that lands on another is seen at once on the map and in the overview shot.

