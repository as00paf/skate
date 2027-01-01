# INP-27: cursor captured during Play in player scenes

During Play the mouse cursor is now captured (hidden and locked) when the active camera follows or is the eyes of a character driven by this machine's input. The mouse turns the camera without holding a button.

- **Esc** gives the cursor back.
- A **left click in the game view** captures it again.
- **Stop**, **Pause**, the **pause menu** and the **inventory screen** release it. When they end (next Play, Resume, closing the menu), the cursor is captured again without a click.

Covered headlessly by `CursorCaptureTest`, `InputSystemCursorCaptureTest` and `PlayerSceneCursorCaptureTest`. The last one builds the real Parkour course and MainScene objects.

## Parkour template (editor)

1. Create a project from the **Parkour** template (or open one), open its course scene and press **Play**.
2. Expected: the cursor disappears at once. Moving the mouse turns the follow camera around the runner, with no button held. WASD moves relative to the camera.
3. Press **Esc**. Expected: the cursor is back and visible. Moving the mouse no longer turns the camera. You can click the editor's toolbar and panels.
   - If the project's pause menu is enabled, Esc also opens it. The cursor stays free while the menu is open. After **Resume**, the cursor is captured again without a click.
4. Without the pause menu: move the mouse back over the **Game** view and left-click. Expected: the cursor is captured again and the mouse turns the camera.
5. Left-click outside the Game view (a panel) while the cursor is free. Expected: the cursor stays free.
6. Press **Pause** in the toolbar (Esc first, to reach it). Expected: the cursor is free while paused. Press **Resume**. Expected: captured again without a click.
7. Press **Stop**. Expected: the cursor is free in edit mode, and the editor camera works as before (right-drag to look).

## MainScene (Skate Game template, editor)

1. Open **MainScene** and press **Play**. Expected: the cursor is captured, and the mouse turns the third-person camera behind the skater.
2. Press the camera-cycle input to switch to the **first-person** camera. Expected: still captured, and the mouse looks around.
3. Cycle to the **spot** camera. Expected: the cursor is released, since this camera films from a fixed spot and follows no one. Cycle back to third-person. Expected: captured again.
4. Esc and click behave as in the Parkour steps 3–4.

## Exported game

1. Export the Parkour project (or the Skate Game project) and start the exported game.
2. Expected: once the scene plays, the cursor is captured and the mouse turns the camera.
3. Press **Esc**. Expected: the pause menu opens (if enabled) with a visible cursor that can click its buttons. Choose **Resume**. Expected: the cursor is captured again.
4. With the pause menu disabled: Esc frees the cursor, and a left click in the window captures it again.

## Scenes that must not capture

- **Falling Blocks**, **Marble Run**, **Racing**: Play shows a normal cursor (no character driven by local input behind the active camera).
- **Feature Showcase**: the cursor stays free while the free-fly or a non-player camera is active (UI buttons stay clickable). It is captured only while a camera follows a locally driven character.

## Notes

- The click that captures the cursor again is also a normal left click for the game. A game that uses the left button for an action sees one press.
- A game that manages the cursor itself can turn this off with `InputSystem.cursorCapture.enabled = false`.
