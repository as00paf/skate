# INP-17: rumble profiles in Key Bindings › Test

What changed:

- The rumble tester in **Key Bindings › Test › Rumble** can now save its settings as named **rumble profiles**. Each
  profile has an id, the strong and weak motor speeds, a duration and a pattern.
- Profiles are saved with the project, in its input settings. Save, rename and delete can each be undone with
  **Ctrl+Z**.
- Game code plays a profile by its id: `InputSystem.playRumble(pad, "hit.heavy")`.

You don't need a gamepad. GLFW cannot drive pad motors, so you won't feel anything; the bars under the buttons show
what would be sent. With a pad connected, **Play** also fills those bars.

## Save a profile

1. Open any project (a new one is fine). Open **Tools › Test Input...** (this opens Key Bindings on the **Test** tab)
   and expand **Rumble**.
2. The **Profile** combo shows **(Unsaved test values)**, and **Delete profile** is greyed out.
3. Set **Strong motor** to about 1.0, **Weak motor** to about 0.2, **Duration** to about 0.15 s and **Pattern** to
   **Pulse**.
4. In **Profile id**, type `Hit Heavy`: a red message says to use lowercase letters, digits, "_" and ".", and
   **Save profile** is greyed out. Change it to `hit.heavy`: the message disappears.
5. Click **Save profile**. The **Profile** combo now shows `hit.heavy`, and **Save profile** greys out again
   (there's nothing new to save).

## Edit, add, rename, delete

1. With `hit.heavy` selected, move **Weak motor** to 0.5: **Save profile** becomes available. Click it.
2. Pick **(Unsaved test values)** in the combo. The sliders keep their values and the id field empties. Set
   **Duration** to 0.4 s, type `land` as the id, and click **Save profile**. The combo now lists `hit.heavy` and
   `land`.
3. Type `hit.heavy` in the id field while `land` is selected: a red "This id is already used." appears and
   **Save profile** is greyed out. Put back `land`.
4. Pick `hit.heavy` in the combo: the sliders jump back to strong 1.0, weak 0.5, 0.15 s, Pulse.
5. Change the id to `hit.big` and click **Save profile**: the profile is renamed and stays first in the list.
6. Click **Delete profile**: `hit.big` disappears and the combo shows **(Unsaved test values)**.
7. Press **Ctrl+Z** with the editor focused: `hit.big` comes back in the combo. Undo again: the rename is undone
   (`hit.heavy`).

## Saved with the project

1. Close the project and open it again. Open **Tools › Test Input...** › **Rumble**: the **Profile** combo still
   lists your profiles, with the values you saved.
2. Optional: open the project file in a text editor. Under `gameplaySettings` › `inputMappings` › `rumbleProfiles`
   you'll find each profile's `id`, `strong`, `weak`, `duration` and `pattern`.

## Without a project

1. From the start screen (no project open), open **Key Bindings** › **Test** › **Rumble**: the tester works as
   before, and instead of the profile controls it reads "Open a project to save rumble profiles."
