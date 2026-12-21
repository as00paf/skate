# INP-38: F11 and Alt+Enter toggle fullscreen in exported games: how to test

In an exported game, **F11** or **Alt+Enter** (either Alt, main or keypad Enter) switches between fullscreen and
windowed. The choice is saved in the game's `game.settings.json` (next to `game.bin`) as
`"options": { "engine.fullscreen": "true" | "false" }` and used at the next launch. With no saved choice the game
starts as the project says (Project Settings, Fullscreen). Editor Play does not react to these keys: only the exported
game's launcher (`GameMain`) has the switch (`engine/launcher/GameFullscreen.kt`).

## Automated (run by the agent)

- `GameFullscreenTest`: F11 toggles both ways and a fresh `GameSettingsStore` on the same file (the next launch) reads
  each choice back; the same for Alt+Enter (left Alt + Enter, right Alt + keypad Enter); Enter alone, a held F11 and
  no key do nothing and save nothing; an unset or unreadable value starts with the project default; toggling keeps the
  player's other options (frame rate).

## Manual (not run by the agent: the run lane cannot press keys)

1. Export any project with Fullscreen on in Project Settings, and run the exported game. It starts fullscreen.
2. Press **F11**: the game goes windowed. Press **F11** again: fullscreen again.
3. Press **Alt+Enter**: windowed. Quit the game (pause menu, Quit).
4. Open `game.settings.json` next to `game.bin`: `options` holds `"engine.fullscreen": "false"`.
5. Run the game again: it starts windowed. Press **Alt+Enter**, quit, run again: it starts fullscreen.
6. Delete the `engine.fullscreen` line (or the file): the game starts as the project's Fullscreen setting says.
7. In the editor, Play the project and press F11 / Alt+Enter: nothing changes in the editor window.
