# GUI-69: an exported game keeps the Windowed choice

The first scene loaded before the saved settings were attached, so the Display option applied the project's default
(full screen) and saved it over the player's choice. The settings are now attached before the first scene loads, and
applying the option no longer saves it: only a choice in the menu, F11 or Alt+Enter does.

## Steps

Use a project with **Full screen** on in Project Settings and a pause menu in its first scene.

1. Export it for Windows and start the game from its builds folder. It opens in full screen.
2. Press Esc and click the **Display** row until it reads "Display: Windowed". The game is now in a window.
3. In the same menu, change **Frame rate** and move the **Volume** slider.
4. Quit from the menu and start the game again. It opens in a window and stays in one. The pause menu shows
   "Display: Windowed", and the frame rate and volume you chose.
5. Press F11 (full screen), quit and start the game again. It opens in full screen.

After step 4, `game.settings.json` beside `game.bin` has `"engine.fullscreen": "false"`.

## Run by the agent

- `GameStartupTest`: the saved choice survives a scene that loads before the settings are attached.
- Run lane (`build.sh run game`) on a copy of CrashBang!'s pack, with Windowed, 30 FPS and volume 0.3 in its settings
  file. Before the fix it opened in full screen and saved `"true"`. After it, two launches in a row opened in a window
  and no saved value changed.

Not run by the agent: the clicks and key presses of steps 2, 3 and 5.
