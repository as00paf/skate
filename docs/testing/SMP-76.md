# SMP-76: Falling Blocks instructions during a game, and texts that fit

## Steps

Create a new project from the **Falling Blocks** template (an older project keeps its old scenes and script), press **Play** and
choose **PLAY**.

1. Read the bottom right corner, then press **H** twice.
   - Expected: the **How to play** panel stands beside the well and covers nothing. H hides it, H shows it again.
2. Press **P**. Press it again, then pause with a gamepad (**Back**).
   - Expected: "PAUSED" with "P to resume" (or "Back to resume") under it, both inside the well.
3. Open the pause menu (**Esc**), choose **Language** ("Langue : Français"), and pause again with both devices.
   - Expected: "PAUSE" with "P pour reprendre" or "Retour pour reprendre", inside the well.
4. Drop pieces (**Space**) until the game is lost, and wait for the next screen.
   - Expected: "PARTIE TERMINÉE" is whole and inside the well, and whole in its box on the next screen.
5. Go back to the menu, turn the touch controls on and play.
   - Expected: the How to play panel does not show, and PAUSE shows "Touchez PAUSE".

## Automated

- `FallingBlocksTemplateTest`: H hides and shows the panel in the game scene.

## Run by the agent (2026-12-29)

- Exported game in a window, English then French, with the input of `docs/testing/SMP-76.jsonl`: jobs
  `20261229-231709-samples-6625` and `20261229-232407-samples-df64`. "PARTIE TERMINÉE" touched the frame inside the well
  and was made smaller after these runs.
- Not seen in a window: the panel hidden by H (covered by the test), and step 5.
