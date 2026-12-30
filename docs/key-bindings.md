# Key Bindings window (EDT-20)

The **Game Actions** tab edits the INP-03 `ActionMap` of the open project (gameplay and UI contexts).

- Actions are grouped by context and category; the search box matches name, id, category and bound input.
- Each binding is a button: click it, then press the new key or gamepad input (mouse buttons are chosen from a menu).
  `x` removes a slot, `+` adds a keyboard, mouse or gamepad binding, `Clear` removes all, `Reset` restores defaults
  (per action, per group, or all).
- Binding an input already used in the same context opens a conflict dialog: **Swap**, **Unbind other** or **Cancel**.
  Escape closes only that dialog and changes nothing.
- Every change runs the `input.editBindings` operation (the same as the CLI and MCP) on the editor's session: an
  undoable `EditBindingsCommand` that mirrors the result into `InputMappings.bindings` and saves the project.
- Profiles are JSON files in `<project>/InputProfiles/`. Save/Delete act on the name in the box; Load, and Paste JSON
  (clipboard import) are undoable. Copy JSON exports the current bindings.
- Gamepad dead zones and sensitivity live only in Project Settings > Input.

These are the project's bindings, the defaults of the game. What a player changes in the game (`ctx.controls`, see
`docs/scripting-api.md`) is kept apart, in the player's `game.settings.json`, and never shows here.

The **Editor Shortcuts** tabs still edit `EditorInputMappings` (editor-only keys) directly. A row stores the pressed key with
its Ctrl, Shift and Alt; the camera and list navigation rows take one key. No editor shortcut fires while a row or the
action list waits for a key.
