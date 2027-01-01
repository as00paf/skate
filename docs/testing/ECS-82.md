# ECS-82: a camera switched in keeps the screen's proportions

What changed: the camera of a new scene, or one a script, cutscene or the C key switches to, draws with the proportions
of the screen at once. Before, it drew a 16:9 picture stretched to the screen until the window was resized.

## A. Scene switch in a game

1. Create a fresh sample: **File > New Project > Falling Blocks**, or `skate sample falling-blocks --dir C:\temp\ecs82`.
2. In **Project Settings**, set the resolution to 1680 x 720 and turn Fullscreen off. Export the game and run it.
3. On the menu, click **PLAY** and do not resize the window.
   - Expected: the cells of the well and the blocks are squares. Before the fix they were about 30% too wide.
4. On an Android phone, export the same project, start it and tap **PLAY**: the blocks are squares too.

## B. Camera switch in the editor

1. Open a Feature Showcase project (**File > New Project > Feature Showcase**) and select its showcase scene.
2. In the viewport's aspect list, choose **21:9**, then press **Play**.
3. Press **C** a few times to go through the scene's cameras.
   - Expected: every view fills the 21:9 picture and cubes and spheres keep their shape.
4. Press **Stop**: the editor camera's view is not stretched.
5. Select the scene's `Camera` and change the aspect list between 21:9 and 9:16.
   - Expected: the camera's wire frustum in the viewport gets wider and narrower with the choice: it shows what the
     camera draws in Play.

## Checked by the agent

- `CameraManagerFrameSizeTest`: the projection after a scene switch and after `SetCamera` at 2244 x 1008, 21:9 and
  9:16, and a resize while a second camera is active.
- `RendererCaptureTest`: a capture after a camera switch, and the size after a resize and an MSAA change.
- `SceneVisualsGizmoTest`: the frustum has the viewport's proportions.
- Part A at 21:9 in a real window, with the Falling Blocks menu changed to start the game by itself after 5 s: cells are square.

## Not run by the agent

- Part A step 4 (a phone) and part B by hand.
