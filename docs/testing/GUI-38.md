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
