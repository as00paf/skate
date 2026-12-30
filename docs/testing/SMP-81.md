# SMP-81: Feature Showcase, one job for each key

## Steps

Create a new project from the **Feature Showcase** template (an older project keeps its old keys and scripts), press
**Play** and click the game view.

| Station | New keys | Old keys |
|---|---|---|
| Achievements | **;** star, **'** trophy case | G, H |
| Stats | **Z** speed (as before), **/** strength, **\\** clear | Z, X, V |
| Quests | **F6** start, **F7** orb, **F8** deliver, then celebrate | B, Y, T |
| Currency | **F3** coin, **F4** buy a hat | 7, 8 |
| Terrain | **Backspace** takes the brown crates | T |
| Animation | **Page Up** plays the cutscene, **Enter** skips it | V |
| Everywhere | **Page Down** shows or hides the instructions | H |

1. Click **Systems**, then **Achievements**, **Stats**, **Quests** and **Currency**, and press the keys of the table.
   - Expected: each panel names the same keys. No key moves the camera, opens the replay or opens another screen.
2. At **Quests**, press **Y**, then **Y** again.
   - Expected: the replay opens, then closes. No orb is taken.
3. Press **T**, then **T** again. Then press **G**, **H** and **V**.
   - Expected: T takes control of the nearest character and gives it back. No quest is delivered, no star is taken, the
     trophy case stays grey, the instructions stay hidden and the cutscene does not start.
4. Click **World**, **Items**, press **T** near `[Items] Player`, then **B**.
   - Expected: the inventory opens, and no "Quest started" message shows.
5. Click **Animation** and press **Page Up**.
   - Expected: the camera flies past the characters for 6 s, or until **Enter**.
6. Choose **Language: Français** in the pause menu and open the four panels again.
   - Expected: the same keys, in French. The instructions name **Page suiv.**

## Automated

- `FeatureShowcaseTypingTest.DefaultKeys_OfTheProject_...`: plays a new project and compares the default keys of every
  project action with the other actions read at the same time (the project's, the engine's, the menus') and with the keys
  of the free-fly camera. It names each clash.

## Run by the agent (2026-12-30)

- Editor Play in a window, `docs/testing/SMP-81-en-ui.jsonl` with `SMP-81-en-keys.jsonl` (job
  `20261230-093529-samples-e9b9`): step 1. In French, `SMP-81-fr-ui.jsonl` with `SMP-81-fr-keys.jsonl` (job
  `20261230-093817-samples-60fa`): steps 2, 3 and 6 (not the Currency panel). Page Up and Enter: job
  `20261230-093127-samples-a360`.
- Without a window (`skate run`, key Backspace): the script takes 3 crates.
- Not run: B at Items (the test above covers the clash), and Backspace at Terrain in a window.
