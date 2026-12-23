# GUI-65: the editor no longer saves the weapon widgets' computed visibility

What changed: the ammo block and the crosshair were hidden by the engine on every editor frame, and the next save wrote
that into the scene. What the engine decides is now kept beside the saved **Visible** and never reaches the file.

| Value | In the editor | In Play |
|---|---|---|
| **Visible** of your own `AmmoWidget` / `CrosshairWidget` canvas | what you set, and the viewport shows it | shown while the player holds a weapon, whatever is saved |
| **Visible** of the `ReloadBar` | what you set | shown while reloading |
| Widgets the engine adds because the scene has none | not there | added, never saved |
| Achievement and quest toasts, the loading screen | a toast still showing at Stop plays out | never saved |

An object is an ammo widget by its tag, `AmmoWidget` (`CrosshairWidget` for the crosshair).

## Steps

1. **File > New Project > FPS arena** and open the scene. Right-click the empty part of the hierarchy, **UI > Canvas**,
   rename it `MyAmmo`, then right-click it and add **UI > Text**. Press **Ctrl+S** and close the editor. The editor has
   no field for a tag, so open `Scenes/Arena.scene` in a text editor, find the object named `MyAmmo` and set its `"tag"`
   to `"AmmoWidget"` (add the line `"tag": "AmmoWidget",` above its `"name"` if there is none). Open the project again.
   - Expected: the text is on screen and the canvas's **Visible** stays on. Before, both went off at once.
2. Copy `Scenes/Arena.scene`, move any object, press **Ctrl+S** and compare the two files.
   - Expected: no `UICanvasComponent` or `UIElementComponent` differs.
3. Press **Play**, fire, reload (**E**), then **Stop**.
   - Expected: your widget and the crosshair show in Play. After Stop your widget shows as in step 1 and the hierarchy
     has no `CrosshairWidget`.
4. Press **Ctrl+S** and compare again.
   - Expected: as in step 2.

## Run by the agent

`GameUiSaveTest`: a new FPS arena with ammo, crosshair, inventory and container screens set visible, on a headless
engine with every system. Editor frames and a save, then Play, Stop with a toast on screen, and a save: every UI
component equals the file both times.

## Not run by the agent

The steps in the window.
