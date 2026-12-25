# Game Viewport

The Game Viewport is the main 3D view of the editor. This is where your scene becomes a place you can walk around, look at and change.

## What it is

The viewport draws the current scene through the editor camera. It is not the game camera: you can fly anywhere without moving the player. Above the 3D image is a toolbar with the tools you need to select, move, rotate, scale and measure objects.

The bar also has Play controls. **Play** starts the scene, **Pause** freezes it while keeping its state, **Stop** ends Play and restores the scene as it was before Play, and **Reset** puts every open scene back to its pre-Play state while keeping Play running. A physics-debug button draws colliders as wireframes, and a camera button takes a screenshot. The full-screen button (or **F12**) fills the editor window with the viewport; the same button in its top-right corner, or **F12** again, brings the editor back with the same tabs in front. A paused game shows a frame and **Paused** in full screen.

In a scene with a **Replay** component, two more buttons work while the game plays. **Replay** opens the Replay screen, where you watch what was just played and export a clip. The film button exports the last seconds to a video straight away: the game waits, the editor stays usable, and the status bar shows the progress and then where the file is. Press the button again to cancel. Set the seconds, quality and folder in [Project Settings](project_settings.md) under **Replay**.

The tabs above the 3D view are the open scenes. Each scene remembers the editor camera position and mode, so switching back to a scene puts you where you left it.

Other windows can be docked over the viewport as tabs: drag a window's tab onto it, or use **Maximize over Game Viewport** in a tool window's tab menu. The viewport then shows a tab bar; click the **Game Viewport** tab to bring it back to the front. Pressing **Play** always brings it to the front.

## How to use it

1. Click an object to select it. The same object is selected in the [Scene Hierarchy](hierarchy.md).
2. Hold the **middle mouse button** and drag to look around. Use **W**, **A**, **S** and **D** to fly, **Space** to go up, **Left Shift** to go down and the **mouse wheel** to zoom. Press **Home** to return to the starting view and **F** to focus the selected object.
3. Choose the tool you need: **1** select, **2** move, **3** rotate, **4** scale, **M** measure. The toolbar shows the same tools.
4. Use **Local/World** to choose the axes of the gizmo, and **Snap** to move in fixed steps. The green handles on a collider change its shape and place; where they lie under a handle of the tool, the tool takes the drag, so choose **Select** to edit a collider. A locked object has no handles.
5. Right-click in the viewport to create an empty object, a cube, a sphere, a cylinder, a plane, a light or a camera, or to add an obstacle. The menu also has **Duplicate**, **Create Prefab**, **Delete**, **Focus Selected** and **Reset Camera**.
6. Drag files from the [Asset Browser](asset_browser.md) into the viewport to place models, prefabs and other assets.
7. Press **F5** to play. While playing, the viewport shows the game as the player sees it. Press **F5** again to stop and get the editor view back.

If the viewport is empty, check that a project and a scene are open. The [Console](console.md) shows load errors, and the [Profiler](profiler.md) tells you whether the frame rate is the problem.

## Related windows

- [Scene Hierarchy](hierarchy.md): the list of objects in the scene.
- [Properties](properties.md): change the selected object.
- [Console](console.md): read errors and warnings.
- [Profiler](profiler.md): measure the frame rate and the time each system takes.
- [Render Graph](render_graph.md): see and tune the render passes behind the image.
