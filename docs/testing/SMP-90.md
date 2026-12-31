# SMP-90: Skate, a cap and glasses to recognise, and a hint for a board out of reach

## Steps

Create a new project from the **Skate** template (an older project keeps its old scene and texts) and press **Play**.

1. Do not move. Expected: on the left, a teal cap with a yellow brim and blue glasses lie on a low wooden stand. The **How to play**
   panel covers neither, and says "pick up the hat or glasses (on the stand at the start)".
2. Walk to the cap and press **F**, then to the glasses and press **F**. Expected: "F   pick up the hat", then "F   pick up the
   glasses"; each disappears, the stand stays.
3. Press **B**, choose the **Hat**, then **Head**; close the inventory. Expected: the skater wears the cap.
4. Walk at least 3 m away from the board and press **E**. Expected: at the top, "The board is too far away.  R to call it".
5. Press **R**. Expected: the board is in the skater's hand and the text is gone.
6. Press **E**, then hold **W**. Expected: the skater gets on and rides.
7. In the pause menu (**Esc**) choose **Language**: Français, and repeat step 4. Expected: "La planche est trop loin.  R pour l'appeler".
8. With a gamepad, walk away and press **Y**. Expected: the board comes at once, without the text, because Y does both.

## Pictures

![First view](SMP-90/first-view.jpg)

The hint in English and French, the board called, the ride:

![Hint, call, ride](SMP-90/board.jpg)

## Automated

- `SkateNewPlayerTest`: a new project played without a window: steps 2 to 6 and 8.
- `Scenarios/recall.scenario.json` in the project: walk away, `toggle_mount`, `mount.recall`, `toggle_mount`, push.

## Run by the agent (2026-12-31)

Exported games in a window with `docs/testing/SMP-90.jsonl`: steps 1, 4, 5 and 6 in English, 1 and 4 in French (set in the project, not
in the pause menu). The wood stand was seen without the player at it: picking up and wearing ran only in the headless test. Not run: a
real gamepad.
