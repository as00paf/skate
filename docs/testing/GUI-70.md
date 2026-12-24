# GUI-70: the menu selection follows the mouse

One button at most is lit in a menu, whatever mix of mouse, keyboard and gamepad drives it. Moving the mouse onto a
button selects it. A mouse at rest lights nothing and takes nothing back once a key or the gamepad moves the selection.

## What changes in the existing screens

- **Pause menu** (Resume to Volume, with the engine's Frame rate and Display rows) and the **Showcase settings
  screen**: the button under a resting mouse no longer stays lit beside the selected one. The button behind an open
  screen goes out too.
- **Inventory and container screens**: the same, and the item line describes the lit slot. It used to describe the slot
  under the resting mouse in some positions.
- **Skill tree**: the same for its buttons and slots. The described skill still changes only by a click, a key or the
  gamepad, so the mouse can cross other skills on its way to Unlock.
- **Editor Play** runs the same code, so it behaves as the exported game.
- **Phone**: a button is lit only while a finger is on it. A menu opened by touch starts with nothing lit; a gamepad
  shows the selection again.

## Steps

1. Create a project from the **Feature Showcase** template and press **Play**.
2. Click **Settings** (bottom left, above **Map**). The screen opens with the volume slider outlined, and Settings behind it is not.
3. Move the mouse onto **Reset**. Only Reset is lit, and the last line reads "Reset gives every action the game's own
   keys back."
4. Leave the mouse there and press **Left**: only **Change** is lit. Press the arrows a few times: Reset is lit only when
   you select it.
5. Move the mouse onto **Close**: only Close is lit, and the last line is the hint again. Press **Enter**: the screen
   closes.
6. Press **Escape** for the pause menu. Move the mouse onto **Frame rate**: only that row is lit. Press **Up**: only the
   row above is.
7. With a gamepad: leave the mouse on Frame rate and use the D-pad. One row is lit at all times. Move the mouse: the row
   under it takes the selection.
8. Stop. Select the **[UI] Settings canvas** object and turn **Pointer selects** off in its UI Canvas. Play, open
   Settings, leave the mouse on Reset and press **Down**: the frame rate **-** button is selected and Reset stays lit
   beside it. This is the option for games that do not want the new rule.
9. Exported game: repeat step 6 with the **Display** row, which editor Play does not have.
10. Android: open the pause menu, tap **Frame rate** and lift the finger. The value changes and no row stays lit.

## Scripts

`ui.hover_changed` (`ScriptUiEvents.HOVER_CHANGED`) reaches Kotlin, Lua and TypeScript scripts with `{ from, to }`, the
widget the pointer left and the one it is over. `ShowcaseSettings.kts` uses it for the line of step 3.

## Run by the agent

- `FeatureShowcaseTypingTest`: steps 2 to 6 in a new Showcase project, headless, with a real mouse position and keys.
- `UiPointerSelectsTest`: mouse, keyboard, gamepad and touch input mixed, the option off, and the pause menu's Frame rate
  and Display rows.
- `ScriptUiHoverTest`: the event in the three languages. `AndroidInputBackendTest`: a finger is reported as touch.

Not run by the agent: steps 7 to 10 on a real gamepad, window, exported game or phone.
