# GPL-44: Config-file inspector for skeleton configs and action sets

Selecting a config file in the **Asset Browser** shows its values as fields in the **Properties** window, with
**Revert** and **Apply** (GPL-26). Until now this covered character configs (`*.character.json`) and animator
controllers (`*.controller.json`). It now also covers:

- **Skeleton configs** (`*.skeleton.json`): a rig family's sockets (a bone and an offset) and equip slots (a slot and
  the socket it uses). Edits apply the next time you press Play.
- **Action sets** (`*.actions.json`): the project's own input actions and contexts (INP-11), such as
  `Assets/Data/input.actions.json`. When you click Apply, the file is saved and the editor reloads its actions at once.
  Key Bindings › Game Actions edits the same actions, with dialogs.

In lists, each item is labelled by its `name`, or by its `id` when it has no name. For example:
- `sockets › head › bone`;
- `slots › HEAD › socket`;
- `actions › Dance › category`.

New **Feature Showcase** projects get `Assets/Data/humanoid.skeleton.json`, a copy of the built-in humanoid
config, so there is a skeleton config to open.

"Action presets" here means action-set files. The engine's code presets (`ActionPresets`) are not files. They are
listed and reset in Key Bindings › Game Actions (INP-18).

## Steps (a new Feature Showcase project)

1. Create a new project from the **Feature Showcase** template and open it. In the **Asset Browser**, open
   `Assets/Data` and select `humanoid.skeleton.json`.
   - Expected: Properties shows the file name and "Changes apply the next time you press Play...". There are two
     sections, **sockets** and **slots**. Under sockets, rows read `head › bone` (`HEAD`), `head › offset › x`, and so on.
     Under slots, rows read `HEAD › socket` (`head`), and so on.
2. Change `HEAD › socket` to `eyes`.
   - Expected: **Revert** and **Apply** become active. Click **Revert**: the value goes back to `head`.
3. Change it again and click **Apply**. Select another file, then select `humanoid.skeleton.json` again.
   - Expected: the value is still `eyes`. Undo (Ctrl+Z) restores the file's previous content.
4. Select `Assets/Data/input.actions.json`.
   - Expected: the hint reads "Apply saves the file, and the editor reloads its actions...". The sections are
     **contexts** and **actions**. Each action's rows are labelled by its name (or id), with its bindings below it
     (for example `... › defaults › #0 › key`).
5. Change one action's **category** and click **Apply**. Open **Settings › Key Bindings › Game Actions**.
   - Expected: the action is listed under its new category.
6. Select a `*.character.json` file (for example a copy under `Assets/Data`), if you have one.
   - Expected: it opens as before.

## Not covered here

- A value that is `null` in the file (for example the `FEET` slot, which has no socket) is not listed, so it cannot be
  set here. Edit the file by hand, or give the slot a socket.
- Fields are plain text, number and checkbox boxes: there is no bone picker and no key capture. The Game Actions tab
  has the dialogs for that.
- Projects created before this task have no `humanoid.skeleton.json` (rule 8). Any `*.skeleton.json` file you add
  opens the same way.
