# GUI-63: the editor no longer saves computed UI values

What changed: while a scene was open in the editor, the map and minimap wrote the position, size and visibility they
computed for each marker into the scene, and the quest, currency, shop and achievement lists wrote their rows. The next
save then changed about 70 UI elements nobody had edited. These values are now kept beside the saved ones and never
reach the file. Maps and lists look and work as before.

| Value | Decided by | In the file |
|---|---|---|
| A map marker's anchors, position, size and visibility | its map, from World X/Z, World Width/Depth or the target | what you set |
| World X/Z of a marker with Tracks Target | the target's position, live | what you set |
| Rows of the quest, currency, shop and achievement lists | the project's quests, currencies, shops and achievements | what you set |

A scene saved before this change opens and works as before: the map ignores a marker's saved position and visibility.

## Steps

1. **File > New Project > Feature Showcase** and open the scene. Copy `Scenes/FeatureShowcase.scene` somewhere.
2. Wait a few seconds and look at the minimap (bottom left of the viewport).
   - Expected: a yellow square in its centre and, at its top edge, the outlined front of the nearest zones, cut at the
     edge. The start view stands in front of the floors, so most of the minimap is empty.
3. Select **Sun**, change its Y position in **Properties** and press **Ctrl+S**. Compare the file with the copy
   (IntelliJ: select both files, **Compare Files**).
   - Expected: no `UIElementComponent`, `UIMapMarkerComponent` or `UIListComponent` differs.
4. With the **Select** tool, click one of the zone strips on the minimap.
   - Expected: it is selected and has size handles, but no yellow anchor markers: its map places it.
5. Press **Play**, fly around, then click **Map** next to the minimap.
   - Expected: the yellow square stays in the centre of the minimap; the full map shows every area and the square moves
     on it as you fly. **Close** and **Esc** hide it.
6. In the legend open **Quests**, then **Currency**.
   - Expected: the quest journal lists the project's quests and the shop lists the hat with its price and stock.
7. Press **Stop**.
   - Expected: the minimap is shown as in step 2.

## Run by the agent

- `FeatureShowcaseSaveTest`: a new Feature Showcase opened on a headless engine with every editor system, five frames,
  a save: every UI component equals the file, with the project's quests, currency and shop loaded.
- `docs/testing/GUI-63.jsonl` in the run lane (steps 1 to 3 and Play): the saved file differs in 5 of 2102 components,
  none of them UI (Sun, environment and prefab data). In Play the minimap shows the centred square and the zones.

## Not run by the agent

- Steps 4, 6 and 7, and the full map of step 5, in the window.
