# EDT-89: F12 full screen no longer adds Undo entries

**F12** (full-screen Game Viewport) is now plain view state, like Maximize (EDT-88). It changes no project data, so it no longer appears in Undo.

## Steps

1. Open a project and its main scene. Open **Command History** (View › Windows) so you can watch the Undo list.
2. Move an object in the viewport. Command History shows one entry, the move.
3. Press **F12**: the Game Viewport fills the editor. Press **F12** again: the normal layout is back. Command History still shows only the move. Before, each F12 added a "Toggle Full Screen" entry.
4. Press **F12**, then **Ctrl+Z**. The move is undone, and the viewport stays full screen. Press **F12** to leave full screen.
5. Press **Ctrl+Y**: the move is redone. Toggling full screen in between did not clear Redo.
6. With a tool window maximized (EDT-88), F12 full screen still turns off when you maximize another window, as before.

## Covered by tests

`ViewportFullScreenTest` uses the real handler and `UndoRedoManager`. It checks:
- F12 is still the default key;
- toggling twice adds no Undo entry;
- Undo after a toggle undoes the edit and leaves full screen on;
- toggling keeps Redo.
