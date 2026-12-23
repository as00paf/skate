# ECS-88: Stats can be added from Add Component

What changed: the Stats component (health, speed, strength...) is offered by **Add Component > Gameplay** and by the
`component.add` operation of the CLI and MCP. Before, only the Feature Showcase had one. A stat typed in the inspector
now takes effect at once, and a line whose min is above its max is ignored until it is corrected.

## In the editor

1. Open any project (**File > New Project > Feature Showcase** works). Select an object in **Hierarchy**.
2. In **Properties**, click **+** beside the search box, then **Gameplay > Stats**.
   - Expected: a **Stats** section appears.
3. Open the section, open **Stats (0)**, click **+** and type `health=80:0:100` in the new line.
   - Expected: a **health** row appears above the list, with base 80 and **Value: 80**.
4. Click **+** again and type `armor=health*0.5`.
   - Expected: an **armor** row shows `health x 0.5 = 40`.
5. Drag the **health** base to about 60.
   - Expected: its value and armor follow (60 and 30).
6. Press **Ctrl+S**, close the project and open it again. Select the object.
   - Expected: both stats are there with the values you left.
7. Add Stats to another object, then press **Ctrl+Z**.
   - Expected: the section disappears. **Ctrl+Y** brings it back.

## From the CLI

With the editor closed, in the project's folder (use your scene's name and an object at its root):

```
skate op component.add . --scene FeatureShowcase --entity Sun --type StatsComponent
skate op stats.set . --scene FeatureShowcase --entity Sun --stat health --base 80 --min 0 --max 100
skate op stats.list . --scene FeatureShowcase --entity Sun
```

Expected: the last command lists `health` with base and value 80, min 0 and max 100.

## Run by the agent

- The CLI commands above on a new Feature Showcase, each in its own process: the last one lists `health` as expected.
- `docs/testing/ECS-88.jsonl` in the editor: Stats is in **Gameplay**, the section opens, **Ctrl+Z** removes it and
  **Ctrl+Y** brings it back.
- `StatsInspectorRenderTest`: a stat typed character by character on a new component. `SessionSaveTest`: add, edit, save
  and reopen.

Not run by the agent: steps 3 to 6 by hand in the editor window.
