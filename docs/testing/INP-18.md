# INP-18: pick and reset action presets in Key Bindings

What changed:

- An **action preset** is a set of actions that engine or game code adds, for example the engine's **Interaction**
  action or the game's **Skate** actions (push, ollie, flip, trick stick...).
- **Key Bindings › Game actions** has a new **Preset** row under the profile tools:
  - The **Preset** combo shows only the actions of one preset, only the project's own actions, or all actions.
  - With a preset picked, **Reset preset** puts every action of that preset back to its default bindings, in one
    step that **Ctrl+Z** undoes.
- Code actions that come from a preset show **(preset: <name>)** instead of **(code)**.

You don't need a gamepad.

## Pick a preset

1. Create a new project and open **MainScene**. Open **Settings › Key Bindings...**; it opens on the **Game actions** tab.
2. Under the profile buttons there is a **Preset** combo showing **All actions**. Open it: it lists **All actions**,
   **Project actions**, **Interaction** and **Skate**.
3. Pick **Skate**: only the skate actions are listed (Push, Manual, Ollie, Flip Trick, Trick Stick Horizontal and
   Vertical, Front Foot Horizontal and Vertical, Turn). Each one shows **(preset: Skate)** next to its name. A **Reset preset** button appears next to the combo.
4. Pick **Interaction**: only **Interact** is listed, showing **(preset: Interaction)**.
5. Pick **Project actions**: only the project's own actions are listed. In a new project with none, the list reads
   "No action matches the search." **Reset preset** is hidden.
6. Pick **All actions**: everything is back, and the search box still filters the list as before.

## Edit and reset a preset

1. Pick **Skate**. Click the first binding of **Ollie** and press **Q**: Ollie now shows **Q** and a `*` (customized).
   Do the same for **Push** with **E**.
2. Pick **Interaction** and rebind **Interact** to **G**.
3. Pick **Skate** again and click **Reset preset**: Ollie and Push are back to their default bindings and lose the
   `*`. Pick **Interaction**: Interact still shows **G** (the other preset is untouched).
4. Press **Ctrl+Z**: Ollie and Push show **Q** and **E** again. The Command History entry reads
   "Reset Skate preset bindings".
5. Press Play and skate: the bindings you see in the list are the ones that work.
