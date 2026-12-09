# INP-24: input goes through an InputBackend (Android groundwork)

What changed: nothing you should notice. Desktop input now reaches GLFW through one class, `GlfwInputBackend`, so an
Android backend can replace it later (TLG-12). Keyboard, mouse, text typing, cursor capture and gamepads must all work
exactly as before. One small difference: the cursor mode is now set on the game window itself rather than on "the
current GL context", which is the same window in practice. With the Vulkan renderer, mouse-look capture may now work
where it did not before.

## Editor

1. Open a project and **MainScene**. In the Scene view, hold the right mouse button and use WASD and the mouse: the
   editor camera flies and looks around as before.
2. Rename an object in the Hierarchy and type `Caf` then `é`: the text is typed correctly. Ctrl+Z undoes the rename
   (Ctrl still works as a modifier).
3. Press **Play**. Click in the Game view if needed: the cursor is captured for mouse look and the camera follows the
   mouse with no jump on the first move. Press **Escape**: the pause menu opens and the cursor is free again.
4. Walk and skate with the keyboard: same as before.

## Gamepad (if you have one)

1. With Play running, plug in a gamepad: the log reads "Joystick N connected: <name>". The sticks, triggers and
   buttons (including the Guide/Home button where it's bound) control the skater as before.
2. Open **Tools › Test Input...**: the Gamepad section shows the axes and buttons moving.
3. Unplug the pad: the log reads "Joystick N disconnected", and the skater stops (no stuck button).

## Exported game

1. Export the project and run the game: keyboard, mouse look and the gamepad behave as in Play.
