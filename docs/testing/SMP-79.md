# SMP-79: Skate explains the board, the tricks on a gamepad, and the hat

## Steps

Create a new project from the **Skate** template (an older project keeps its old scene and texts) and press **Play**.

1. Read the **How to play** panel.
   - Expected: it names E (get on or off the board), R (call it), W (push), the ollie, the flip trick, the manual, F (pick
     up) and B (inventory). The skater wears no hat and no glasses.
2. Walk to the cap on the stand in front, on the left (two boxes before SMP-90).
   - Expected: at the top of the screen, "F   pick up the hat".
3. Press **F**.
   - Expected: the cap is gone, and the text reads "You have the hat.  B to wear it".
4. Press **B**.
   - Expected: the inventory opens and the How to play panel is hidden.
5. Choose the **Hat**, then **Head**, and close the inventory.
   - Expected: the skater wears the cap, and the panel is back.
6. Open the pause menu (**Esc**), then **Customize**.
   - Expected: the panel is hidden in both, and back after closing them.
7. Press **E** near the board (**R** first if it is far), hold **W** to push, then hold and release **Space** on flat
   ground and tap **J** in the air.
   - Expected: after the landing, "Kickflip" shows in yellow for 2.5 s.
8. Do the same with a gamepad: Y, A, then the right stick down and up.
   - Expected: every line of the panel names a button or a stick move ("Right Stick down, then up   ollie"), no key. The
     prompt reads "D-pad Up   pick up the hat", and "Ollie" shows after the landing.
9. In the pause menu, change **Controls** to each other scheme with the gamepad.
   - Expected: the trick lines follow the scheme and never show a key.
10. Choose **Language: Français** and repeat steps 2 and 3.
    - Expected: the texts are French, and the panel covers neither the prompt nor the message.

## Automated

- `SkateNewPlayerTest`, a new project played without a window: getting on, pushing and a trick show the trick's name, with
  keys and with a gamepad; the hat has a prompt, is picked up with a message, and is worn only once equipped.
- `ActionPlaceholdersTest`: on a gamepad, a trick without a button is named by its stick move in every control scheme.
- `UiModalTest`: a canvas with **Hidden by menus** is not drawn under an open menu.

## Run by the agent (2026-12-29)

- Exported game in a window, English with keys (`docs/testing/SMP-79-en.jsonl`, job `20261229-213814-samples-2a1f`): steps
  1 to 5, the pause menu and step 7. The prompt and the message have moved to the top of the screen since that run.
- Exported game in a window, French with a scripted gamepad (`docs/testing/SMP-79-fr.jsonl`, job
  `20261229-214629-samples-9a5c`): the panel, the prompt, the message, the inventory, the worn cap and "Ollie".
- Not run: the Customize page itself, the other control schemes in a window (step 9), the glasses, and a real gamepad.
