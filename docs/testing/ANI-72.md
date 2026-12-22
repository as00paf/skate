# ANI-72: Manual test steps (the Animator window says why an edit is refused, in English and French)

## 1. English

1. Start the editor in English and create a new project from the **Feature Showcase** template.
2. In the Hierarchy, select `[Animation] Blend tree`. In the Inspector, on its Animator, click **Edit** next to the
   controller: the Animator window opens.
3. Click the `locomotion` state and press **Delete**. It is the only state, so it stays, and the window shows in red:
   `A controller needs at least one state.`
4. In the **Parameters** list, click the trash button of `speed`. It stays, and the window shows:
   `The parameter "speed" is still used by: locomotion`

## 2. French

1. With that message still shown, choose French in **Settings > Language**. The message becomes:
   `Le paramètre « speed » est encore utilisé par : locomotion`
2. Click the `locomotion` state and press **Delete**: `Un contrôleur a besoin d'au moins un état.`

## Covered by tests (no window)

- `ControllerMessagesTest`: every reason, caused by a refused edit, in English, in French and in the command line text.
- `AnimationAudioScriptOpsTest`: the edit operation (CLI and MCP) says why a controller is not valid.
