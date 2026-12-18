# Testing GUI-38: screen aspect ratio (slice 38a: game UI canvas)

Slice 38a adds the canvas side only. The camera (ECS-60), letterbox (TLG-141), Android safe area (AND-35), editor
ratio presets (EDT-208) and the Feature Showcase station (SMP-25) come with their own slices and steps.

## Setup

1. Open the editor on any project and open a scene (an empty scene is fine).

## New canvases fit any ratio (Screen match: Expand)

1. Hierarchy: right-click > UI > Canvas.
2. Select the canvas. In the inspector, **Screen match** shows **Expand**. The fields **Use safe area** (on),
   **Min aspect** (0) and **Max aspect** (0) are listed under it, each with a tooltip.
3. Select an older canvas from a scene saved before this change (for example a template's HUD canvas): its
   **Screen match** is **Blend**, and its layout is unchanged.

## Max aspect keeps a HUD near the centre on wide screens

1. Under the new canvas, right-click > UI > Button twice. Set the first button's anchor preset to **Top Left**, the second
   to **Bottom Right**.
2. Make the viewport panel much wider than tall (dock it across the whole editor width, or undock it and stretch it).
   The buttons sit in the viewport's far corners.
3. On the canvas set **Max aspect** to `1`. The buttons move in, to the corners of a centred square as tall as the
   viewport. Selecting a button shows its rect gizmo on the moved button, and dragging it still works.
4. Set **Max aspect** back to `0`: the buttons return to the far corners.
5. Same with **Min aspect** `2` and a viewport taller than wide: the buttons move to a centred band of ratio 2:1.

## Expand vs Blend

1. Add a Panel under the canvas, anchor preset **Center**, width `1920`, height `1080`.
2. With **Screen match: Expand**, resize the viewport to any shape: the panel always fits whole inside the viewport,
   touching two opposite edges.
3. Switch to **Blend**: on a very wide or very tall viewport the panel goes past two edges (the old behaviour).

## Play

1. Press Play with the button canvas from above: clicking each corner button highlights it at the moved position
   (with Max aspect set), and nothing reacts in the empty side bands.

## Not run by the agent

- The safe area on a phone (notch, system bars): nothing writes it on desktop; AND-35 wires Android.
- Constant physical size on a HiDPI monitor: the editor viewport and the game window set the DPI scale in EDT-208 and
  TLG-141. The behaviour is covered by `UiLayoutRootRectTest.ConstantPhysical_UsesTheDisplayDpiScale`.
- The steps above were checked against the code and the unit tests (`UiCanvasScalerTest`, `UiLayoutRootRectTest`,
  `UiSafeAreaHitTest`), not clicked through in a window.

# Feature Showcase: the Screen ratios station (slice 38f, SMP-25)

## Setup

1. New Project > **Feature Showcase** (a new project: older showcase projects do not have the station). Open the
   `FeatureShowcase` scene.
2. In the legend (top left) click **Screen ratios: between Particles and PostFX**: the camera flies to the `Ratios`
   pad, between the Particles pad and the PostFX pad. You see a white 16:9 board with a red (top left), blue (top
   right), green (bottom left) and yellow (bottom right) block in its corners, and a sign at the pad's right edge.

## In the editor

1. In the Hierarchy select `[Ratios] HUD canvas`: the inspector shows **Use safe area** on, **Max aspect** `2.333`
   and the canvas not visible. `[Ratios] Panel canvas` shows **Screen match** `Expand`. `[Ratios] Camera (FIT)` shows
   **Fov axis** `FIT`.
2. Press Play. Top right, left of **Reroll island**, click **Screen ratios**: four pink labels appear in the corners
   of the game view (**Top left**, **Top right**, **Bottom left**, **Bottom right**) and a dark panel in the middle
   ("This panel is on an Expand canvas: it stays whole" and three lines of instructions). They draw over the
   showcase's own overlay.
3. Press **C** three times: the view switches to `[Ratios] Camera (FIT)`, looking straight at the board with its four
   coloured blocks on screen.
4. In the viewport toolbar open the aspect dropdown (EDT-208) and pick each preset in turn:
   - **16:9**: the pink labels sit in the four corners of the image; the board fills about three quarters of it.
   - **21:9**: same, wider; the board has more room on its sides.
   - **32:9**: the pink labels move in: they sit in the corners of a centred 21:9 band, not at the far edges.
     The board stays whole in the middle.
   - **4:3** and **9:16**: the labels stay in the image's corners; the panel shrinks to stay whole; the board's four
     blocks stay on screen, with more room above and below it.
   - **9:19.5** with **Simulate safe area** on: the top labels move down, clear of the simulated notch; the panel
     and the four blocks stay whole on screen.
   - **Free**: back to the panel's own shape.
5. Click **Screen ratios** again: the labels and the panel disappear. Press **C** once more to return to `Camera`.
   Stop.

## In a game

1. Export the project (File > Export) and run the game. Click **Screen ratios**, press **C** three times, then resize
   the window very wide and very tall: the same behaviour as the presets above (no safe area on desktop).

## Headless

- `skate test <project>` runs `Scenarios/areas/ratios`: three `camera.cycle` taps reach the FIT camera, the board
  and the camera stay put, no ERROR is logged.
- `FeatureShowcaseRatiosTest` checks the layouts at 9:19.5 (44 px notch on top), 19.5:9 (notch on the left), 32:9 and
  16:9, the FIT framing, and the button.

## Not run by the agent

- The editor's aspect dropdown and **Simulate safe area** (EDT-208 is not on master yet when this was written: steps
  4 checked against its design, `docs/design/GUI-38.md` §4).
- A real phone notch (Android, AND-35).
