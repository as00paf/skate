# SCR-81: scripts read and set a UI slider

The volume row of the Showcase settings screen is a slider that a script (`ShowcaseSettings.kts`) drives.

## Setup

1. Create a new project from the **Feature Showcase** template (an older project keeps its old scene and scripts), open
   the `FeatureShowcase` scene, press **Play** and click in the game view.

## Keyboard

1. Press **M**. The Settings screen opens with the Volume slider outlined in yellow, full, and `Volume: 100%`.
2. Press **Left** twice: `Volume: 90%`, the bar shrinks and the sound gets quieter. **Right** goes back up.
3. **Down** goes to the Music slider (SMP-98), **Up** comes back to the slider.

## Mouse

1. Click in the middle of the slider: `Volume: 50%`.
2. Hold the button on the slider and drag down onto the **-** of Frame rate, then sideways: the volume follows the mouse,
   and **-** does not light up. Let go: the frame rate has not changed.
3. Move the mouse over the buttons: one at most is lit.

## Gamepad

1. Open the screen (**LB** until **Settings** is highlighted, then **A**). The D-pad or left stick, left and right,
   moves the volume; down leaves the slider. Hold left: it goes on to 0%.

## Pause menu

1. Close the screen, press **Escape**: the pause menu's Volume slider shows the same value. Change it, resume, press
   **M**: the settings slider has the new value.

## Scripts

`getComponent(ScriptUiSlider::class)` (Lua, TypeScript: `"UiSlider"`) has `value`, `min`, `max`, `step`, `enabled` and
`setRange(min, max)`. A move by the player sends `ui.value_changed` (`ScriptUiSliderChange`: `entity`, `value`). A
disabled slider is dimmed.

## Run by the agent

- `FeatureShowcaseTypingTest`: the keyboard steps and the drag, in a new Showcase project, headless.
- `ScriptUiSliderTest`: the API and the event in Kotlin, Lua and TypeScript.

Not run by the agent: a real gamepad (the UI reads it through the same left and right as the keys) and what is heard.
