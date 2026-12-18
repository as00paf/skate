# Game UI in the edit view

The viewport toolbar's **Game UI** button (an eye, after the navigation overlay button) sets what the viewport shows of
the game's UI canvases in edit mode. Each click moves to the next view:

| View | Icon | What the viewport draws |
|---|---|---|
| All (default) | eye | Every canvas, as the game draws it. |
| Selected canvas | crosshairs | Only the canvas of the selected UI element (or of the selected canvas object); nothing when the selection is not UI. |
| Hidden | crossed eye | No game UI. |

In All and Selected canvas, selecting a UI element dims the other elements of its canvas to 30 % opacity, so the
element you edit stands out. Its parents and children stay at full opacity. Nothing in the scene changes: the view is
an editor setting (`gameUiView` in the editor settings), and Play always draws the whole UI as the game does.

UI scripts read the view as `window.game_viewport/toolbar.game_ui` (`all`, `selected_canvas`, `hidden`) and press the
button to cycle it.

## Messages that start hidden

The edit view draws every element whose `visible` is true. A HUD message that a script shows later (a countdown, "Missed
gate!", a lap counter) should be saved with `visible = false` on its `UIElementComponent`, and the script sets it to
true when the message appears. Then the edit view shows the HUD as the player first sees it, instead of every message
stacked on top of the scene.
