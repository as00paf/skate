# GUI-35: `{action:<id>}` in game UI text shows the action's current bindings

Game UI text (UI Text components, button labels, list rows) can contain `{action:<id>}`. At draw time it is replaced
by the names of that action's bindings for the active input scheme: keyboard/mouse or gamepad. Names come from the
game string tables (`binding.*` keys, EN/FR), so they follow the language. When an action has several bindings in
the scheme they are joined with " / ". An action with no binding in the active scheme shows its bindings of the
other scheme. An unknown action id is left as written, so a typo stays visible.

A ready-made key uses it: `pause.hint` = "Press {action:ui.pause} to pause" (FR: "Appuyez sur {action:ui.pause} pour
mettre en pause").

## Steps (editor Play, with a gamepad at hand)

1. Open any project with a scene (for example Feature Showcase) and open its scene.
2. Create an empty GameObject named `HintCanvas` and add the **UI Canvas** component (Add Component > UI).
3. Create a child of `HintCanvas` named `Hint`. Add **UI Element** (width 800, height 60) and **UI Text**. In UI Text,
   set **Key** to `pause.hint`.
4. Unplug the gamepad, press **Play**: the label reads **Press Esc to pause**.
5. Plug in the gamepad and press any button or move a stick: the label changes to **Press Start to pause** within a
   frame. Press a keyboard key or move the mouse: it goes back to **Press Esc to pause**.
6. Open the pause menu (**Esc**) and use **Language** to switch to French, then close the menu: the label reads
   **Appuyez sur Échap pour mettre en pause** (and **Appuyez sur Start pour mettre en pause** on the pad). Switch back
   to English.
7. Stop Play. **Window > Key Bindings** (UI context): rebind **Pause**'s keyboard slot to **P**. Press Play: the label
   reads **Press P to pause**. Reset the Pause binding afterwards.

## Notes

- The placeholder is expanded after the string lookup, so it also works inside strings with `%s` arguments and in
  plural strings.
- Resolved names are cached and refreshed when the bindings change (rebind, profile load), when the active scheme
  changes and when the language changes.
- Headless check: `ActionPlaceholdersTest` loads the real `bindings*.properties` and `hud*.properties` tables and
  checks Esc / Start, device switch, rebind, French, and the UI render path for texts and button labels.
