# SMP-50: Showcase overlay zones

The Feature Showcase's overlay now follows the five zones. SMP-46 to SMP-49 had already given four zones a floor of
their own (all the same grey) and drawn those floors on the maps. New here:

- **Legend**: Overview, then one section per zone (Rendering, Physics, World, Characters, Systems) with a header that
  opens and closes it and a **View zone** button. One zone is open at a time, so the list never reaches the minimap.
- **View zone**: flies to a view of the whole zone.
- **Floors**: one floor per zone, named and tinted: `Floor rendering` violet, `Floor physics` ochre, `Floor world` green
  (it was `Floor`), `Floor characters` rose, `Floor systems` blue. The Swim deck has the World colour.
- **Maps**: each zone is filled and outlined in its colour. The minimap shows 200 m around the camera (it was 36 m):
  the camera stands outside the floors in the overview and zone views, so the minimap was empty there.
- **Area names** in the legend say what to see in the area, no longer in which row it used to be.

Not done: the **floor label** at each area's near edge. The engine has no text in the 3D world (see *Known*).

## Setup

1. **File > New Project > Feature Showcase** (or `skate sample feature-showcase --dir C:\temp\smp50`). An older
   showcase project keeps its old scene.
2. Open the `FeatureShowcase` scene. The Hierarchy lists the five `Floor <zone>` objects at the root.
3. Press **Play** (or export and run the game).

## Steps

1. The start view shows five floors in five colours. The legend's five headers have the same colours. Rendering is open
   (`- Rendering (6)`), the others are closed (`+ Physics (5)`, ...).
2. Click **+ Systems (9)**: its nine areas open under it, Rendering closes and the headers move up. The panel ends above
   the minimap.
3. Click **- Systems (9)**: it closes. All five headers are closed and the panel is short.
4. Click **View zone** beside each of the five headers: the camera flies to that zone and its whole floor is on the
   screen (the overlay's panels cover part of it). The minimap shows the zone outlines.
5. Open a zone and click an area: the camera flies to that area, as before. **Overview (start view)** goes back.
6. In Systems, click **Achievements**: its panel opens. Click any **View zone**: the panel closes.
7. Click **Map**: the five zones are outlined in their colours and the yellow square is the camera. **Esc** closes it.
8. Keyboard or gamepad: **Tab** to the legend, arrows (D-pad) to move, **Enter** (A) opens a zone or flies.
9. **Esc**, switch the language to French, resume: the headers read Rendu, Physique, Monde, Personnages, Systèmes and
   the buttons **Voir la zone**.
10. Phone ratio: set **Project Settings > resolution** to 2340 x 1080 with fullscreen off, export and run (or run the
    Android export). Open Systems: the list still ends above the minimap.

## What the tests cover

- `FeatureShowcaseGameCodeTest`: the project's compiled `Code/ZoneLegend.kt`. Every header opens its zone and closes the
  others; rows keep their gap, stay in the panel and the panel ends above the minimap at 16:9, 19.5:9, 20:9 and 21:9.
- `FeatureShowcaseSmokeTest`: a click on every View zone and area button flies the camera to its view.
- `FeatureShowcaseTest`: each zone view frames the whole zone, both maps outline every zone, the minimap reaches a floor
  from every zone view and the overview, and every string exists in English and French.
- `ShowcaseLayoutTest`: one floor per zone, with its name and colour.
- Seen in the run lane at 16:9 and 1800 x 831 (19.5:9), driven with the keyboard's UI actions.

## Images that change

Only the floor colour differs, checked on the two shots' diff sheets. No baseline was re-taken:

- `Scenarios/shots/overview` (28.0% of the pixels) and `Scenarios/shots/surfaces` (11.8%): both **fail until their
  baselines are signed off** and re-taken with `skate test <project> --update-baselines`. The 33 area scenarios pass.
- Views of `ShowcaseParityViews`: `showcase-ui-overview` (floors, legend and minimap) and every `showcase-<area>` view
  with a zone floor in frame.

## Known

- **Floor labels** wait for world-space text in the engine. Labels baked into textures would not follow the language.
- The legend opens and closes in Play only: it is the project's game code. In the editor's edit mode it stays as saved.
- The full map cut the names of the small pads (Achievements, Quests, ...) until SMP-83.
- Not run by the agent: a gamepad, a phone, and the switch to French in a window.
