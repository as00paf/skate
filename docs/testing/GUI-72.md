# GUI-72: a long quest message is shown whole

The quest message at the top of the screen, and the achievement message, break a long title or description into lines,
and the panel grows down to hold them. A message that fits on one line looks as before.

## Steps

1. Create a new project from the **Feature Showcase** template, so that no quest has started yet, and press Play.
2. Press **B** to start the orb hunt. The message at the top reads "Collect the three orbs and bring them to the pad.",
   on two lines inside the dark panel. It slides in and out completely.
3. Press **Y** three times, then **T**: the messages that follow are whole too, and the one-line ones have the usual
   panel height.
4. Stop. Create a second project from the template, press Play, open the pause menu with **Esc** and change the
   language to French. Close the menu and press **B**: "Ramassez les trois orbes et apportez-les sur la plaque." is
   whole.

## Run by the agent

- `QuestUiTest`: both messages, a longer message and a long title at 1280x720; every line is inside its part of the panel.
- The Feature Showcase at 1280x720 with the start action, in English and French: `GUI-72/toast-en.png` and
  `GUI-72/toast-fr.png`. The message is still off screen in the first frames, before the panel has its final height.

Not run by the agent: a visible window, and the language change from the pause menu (the project's saved language was
set instead).
