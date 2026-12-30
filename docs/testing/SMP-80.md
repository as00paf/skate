# SMP-80: FPS arena waits for the player, and its gamepad panel names only what a gamepad can do

## Steps

Create a new project from the **FPS arena** template (an older project keeps its old script and texts) and press **Play**.

1. Do not touch anything and read the **How to play** panel.
   - Expected: "Move or fire to start" stands beside the panel, the time stays 0:00, the health stays 100, and no enemy
     attacks. After about 12 s the panel closes, the time runs, and wave 1 comes about 2 s later.
2. Keep standing still until you die.
   - Expected: the panel is closed and covers no part of the end text.
3. Press **R**. While the panel is open, walk one step.
   - Expected: before the step nobody attacks; the step starts the time and wave 1.
4. Let the enemies kill you, open the pause menu (**Esc**) and choose **Restart**. Wait, then walk one step.
   - Expected: the same as after R, and the enemies move and attack.
5. Push a gamepad stick a little (or press a button) and read the panel (right stick click shows it).
   - Expected: no key and no "1 / 2 / 3 / 4". Running reads "Left Stick   run (push it all the way)", and a line says
     to walk over a weapon or ammo to pick it up.
6. Choose **Language: Français** in the pause menu, then **Restart**.
   - Expected: the panel is in French, and "Bougez pour commencer" stands beside it, not under it.

## Automated

- `FpsArenaGameTest`, a new project played without a window: nobody attacks until the panel closes or the player moves,
  and the same after a restart; the panel's gamepad lines name no key and no weapon slot.
- `ActionPlaceholdersTest`: a text with a `.gamepad` variant shows it on a gamepad only.

## Run by the agent (2026-12-29)

- Exported game in a window, English and French, input played from `docs/testing/SMP-80-en.jsonl` and
  `SMP-80-fr.jsonl`: steps 1, 2 and 5 in both languages, step 3 in English, step 4 in French (jobs
  `20261229-211236-samples-6204`, `20261229-213453-samples-6eb0`). The first French text ran under the panel; the shorter
  one does not (job `20261229-214008-samples-4b7c`).
- Not run: a real gamepad (its input was scripted), and firing as the first action.
