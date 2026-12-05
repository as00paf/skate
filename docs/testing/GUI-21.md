# GUI-21 test steps: Map components in the editor

The Feature Showcase already has a full map and a minimap (GUI-13), so nothing has to be created. Use a NEW project
(existing showcase scenes don't change).

1. `.\gradlew.bat run`, create a NEW project and open the Feature Showcase scene.
2. Hierarchy: the `[UI] Minimap` object (under `MapCorner`, bottom left of the screen) and the hidden `[UI] Map` canvas
   (child `FullMap`) each carry a **UI Map** component; their pads and the yellow `You` square carry **UI Map Marker**.
3. Press Play: the minimap follows the camera. Click **Map** (next to the minimap) to open the full map with every area
   name; **Close** or Esc closes it.
4. Stop Play, select `FullMap` → Inspector: UI Map fields; Target/Open Button/Close Button are object pickers.
5. Select any other UI object (e.g. an empty UI Element) → **Add Component** → type "map": **UI Map** and
   **UI Map Marker** are listed; add one, then Undo (Ctrl+Z) removes it.
6. Switch the language to French: the entries read "Carte d'interface" and "Marqueur de carte d'interface".
