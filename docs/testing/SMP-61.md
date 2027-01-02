# SMP-61: the Showcase's settings screen

A settings screen driven by a script (`ShowcaseSettings.kts`): volume, frame rate, fullscreen and a key to rebind.

## Setup

1. Create a new project from the **Feature Showcase** template (an older project keeps its old scene and scripts), open
   the `FeatureShowcase` scene and press **Play**. Click in the game view.

## Keyboard

1. Press **M**. The **Settings** screen opens with the Volume slider highlighted. The **Settings** button above
   **Map**, bottom left, opens it too.
2. Press **Left** four times: `Volume: 80%`, and the sound gets quieter.
3. **Down** three times (past Music and Effects), **Right**, then **Enter**: the frame rate goes from `Game default` to `30 FPS`. Each Enter goes one step
   further, up to `Uncapped`; **-** goes back.
4. **Down**, **Enter** on **Switch**: `Display: Fullscreen`. In the editor the window does not change (step 1 of
   *Exported game* checks it).
5. **Down**, **Left** twice, **Enter** on **Change**: the yellow line asks for a key or a button. Press **Escape**: it says
   `Cancelled: nothing changed.` and the screen stays open.
6. **Enter** again, then **O** (which starts the Online race): `Ping is now O. Its old key goes to: Online: start race.`
   The Ping line says `O / Y`, and so does the line at the top right of the game (`showcase.ping (O)`).
7. Press **O**: `Ping pressed: 1`. It counts only presses made after the change, not the one that chose the key.
8. **Right** twice, **Enter** on **Reset**: the Ping line is `P / Y` again.
9. Press **Escape**: the screen closes and the pause menu does not open. Press Escape again: the pause menu opens, and
   its Volume, Frame rate and Display show the same values. Close it.

## Gamepad

1. Press **LB** until **Settings** is highlighted (LB and RB go through all the buttons), then **A**. The screen opens.
2. The D-pad or the left stick moves the highlight and **A** presses: change the volume and the frame rate.
3. On **Change**, press **A**, let go, then press **X**: `Ping is now X.` The X press does nothing else; the next one
   counts. **Start** instead of X cancels.
4. Press **B**: the screen closes. Open it again and press **Start**: it closes and the pause menu stays closed.

## French

1. Open **Esc > Language** (the project needs French in **Project Settings > Languages**), pick French, open the screen:
   every line is in French and fits.

## Exported game

1. Export the project, start the game, open the screen and choose **Switch**: the game goes fullscreen at once, and back.
2. Set a volume, a frame rate and another key for Ping, quit and start the game again: all three are kept.

## Run by the agent

`FeatureShowcaseTypingTest` presses the keys of *Keyboard* steps 1 to 9 in a new project, headless. The open
screen was checked in shots at 1280x720 in English and 1024x768 in French.
Not run: the gamepad steps, the exported game and what is heard.
