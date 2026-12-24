# SMP-73: the Showcase settings screen adds and removes a key

## Setup

1. Create a new project from the **Feature Showcase** template (an older project keeps its old scene and scripts), open
   the `FeatureShowcase` scene, press **Play** and click in the game view.
2. Press **M** (or click **Settings**, bottom left). The Ping line reads `Ping: P / Y` with **Change**, **Add** and
   **Reset**; the **Remove** line under it has one button for each key, **P** and **Y**.

## Mouse

1. Click **Add**, then press **0**. The yellow line says `Ping has one more key: 0.`, the Ping line `P / Y / 0` and the
   Remove line has a third button, **0**. Press 0: `Ping pressed: 1`.
2. Click **Add**, press **0** again: `Ping already has 0.` Click **Add**, press **O**: `Ping has one more key: O, shared
   with: Online: start race.` Both actions keep it. Click **Add** once more: `Ping has four keys: remove one first.`
3. Click **P** on the Remove line: `P is no longer a key of Ping.` Press P: the counter stays. Press 0: it goes up.
   Click **O** on the Remove line too.

## Restart

1. Stop, press **Play** again and open the screen: `Ping: Y / 0`. Close the editor, open the project again, Play: the same.
2. Click **Reset**: `Ping: P / Y`.

## Keyboard

1. From the Volume slider press **Down** three times, then **Left**: **Add** is lit. **Enter**, then **0**: added.
2. **Down**: a button of the Remove line is lit. **Enter** takes that key away and the selection stays on the line. Take
   them all away: the line reads `Ping: none` and **Add** is lit.
3. **Right**, **Enter** on **Reset**: `P / Y` again.

## Gamepad

1. **LB** until **Settings** is highlighted, **A**. With the D-pad go to **Add**, press **A**, let go, press **X**:
   `Ping has one more key: X`, with the actions that share it if any. Press X: the counter goes up.
2. D-pad down to **X** on the Remove line, **A**: it is gone. Go to **Reset**, **A**: `P / Y`.

## Run by the agent

- `FeatureShowcaseTypingTest`: Mouse, Restart (a second Play) and Keyboard, in a new Showcase project, headless.
- `ScriptControlsTest`: an added and a removed key are read back from the settings file by a new run.
- The open screen was checked in an editor Play window with four keys, in French (the longer texts).

Not run by the agent: a real gamepad, closing and reopening the editor, and the screen in English in a window.
