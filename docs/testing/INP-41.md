# INP-41: typing in a game text field presses no game key

While a game text field has the focus, keys only write text. Escape, menu navigation (Enter, Tab, arrows) and the
gamepad work as before. A key that is still held when the focus leaves does nothing until it is pressed again. A click
on nothing (no widget under the pointer, no modal dialog open) now takes the focus away from a text field.

## Steps

1. Create a project from the **Feature Showcase** template and press Play. Open **Systems** in the area list and click
   **Online (Host / Join, race)**.
2. Click **Your name** and type `owasd`. The field shows `owasd`; the race stays in the lobby and the camera does not move.
3. Click the scene beside the panel, away from any button. The caret goes away. Hold **W**: the camera flies forward.
   Press **O**: the countdown starts, and the name is unchanged.
4. Click **Your name** again, hold **W**, and while you hold it click beside the panel. The camera stays still. Let go
   of W and press it again: the camera flies.
5. Click **Your name** and press **Escape**: the pause menu opens.
6. With a gamepad connected, click **Your name** and press **Y** on the pad: the ping action still runs.

Moving the mouse over a text field gives it the focus, as before, so the keys then go to the field too.

## Automated (run by the agent)

- `FeatureShowcaseTypingTest`: a created showcase project on the headless play engine, with key events: O W A S D in the
  name field, a key held while the focus leaves, then W and O again.
- `TypingGateTest`: Escape, menu navigation, gamepad actions and the device switch while typing.
- `UiTextInputSystemTest`: when a field counts as being typed in.

## Not run by the agent

The steps above in a window with a real keyboard and gamepad.
