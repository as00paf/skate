# AND-5 manual test: Android input (gamepads, touch as the UI pointer)

Branch: `agents/input`. AND-5 adds the Android input backend:
- gamepads in the engine's standard layout: buttons, sticks, triggers, the D-pad from keys or the hat;
- hot-plug: a pad takes the first free slot when it connects and keeps it until it disconnects;
- rumble through the pad's `VibratorManager`;
- touch as the UI pointer: the first finger is the mouse's left button, other fingers are ignored. There are no
  on-screen game controls and no keyboard input yet.

Everything below runs through the build queue, from the repository root in WSL. The builder boots the emulator; do
not start it yourself.

## A. The mapping and the event queue (JVM, no emulator)

1. `tools/herdr/build.sh android test`
   Expected: exit 0, `tests: 53 run, 0 failures`. The 18 new tests are in `com.pafoid.skate.android.input`. They
   check that:
   - every Android pad key maps to its engine button, and the trigger keys press the trigger axis fully;
   - sticks and the hat map to the engine axes and the D-pad, and triggers read -1 (released) to 1 (pressed);
   - a press and release inside one frame still reads as one press;
   - pads keep their slot while another pad is unplugged;
   - a touch is a left click with no drag delta on the first frame;
   - rumble amplitudes are correct on one-motor and two-motor pads.

## B. On the emulator

2. `tools/herdr/build.sh android device`
   Expected: the 5 tests of `AndroidInputDeviceTest` pass. They run Android's own `KeyEvent` and `MotionEvent`
   objects through the running `PlayerActivity` into an engine `InputProvider`:
   - the engine finds the Android backend;
   - only pads take a slot (the emulator has none);
   - a pad's button, stick, trigger and hat reach the engine pad, and removing the device disconnects it;
   - a keyboard key is left to the system;
   - a touch is the left button at the finger's position.

   `ShowcasePlayerTest` fails on this branch as on `agents/android` (not caused by AND-5): the engine stops in
   `ActionPlaceholders` with `PatternSyntaxException ... \{action:([A-Za-z0-9_.\-]+)}`, because Android's regex engine
   needs the closing `}` escaped. It is reported to the lead for its owner.
3. In the job's `logcat.txt`, search for `Input devices:`. Expected: one line listing the emulator's devices
   (`qwerty2`, `virtio_input_multi_touch_*`, ...). None of them is a pad.

## C. On a phone with a real pad (optional, needs a device and a Bluetooth or USB pad)

The emulator cannot plug a pad. On a phone, once a game APK can be installed (AND-7):
4. Start the game, then connect the pad. Expected: logcat (`SkateEngine`) shows `Joystick 0 connected: <pad name>`,
   and the pad drives the player.
5. Press A on the pause menu, and move with the D-pad. Expected: the menu follows the pad. Pressing B does not close
   the app: the pad's B goes to the game, not to the system's back.
6. Disconnect the pad. Expected: `Joystick 0 disconnected`. Reconnect it: it is joystick 0 again.
7. Trigger a rumble (a game action that plays a rumble profile). Expected: the pad vibrates and then stops.
8. Tap a pause-menu button. Expected: it activates as a mouse click would.

## D. Desktop unchanged

9. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.input.*" --tests "com.pafoid.skate.engine.ecs.systems.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line. On the desktop, the new `InputBackend.pollEvents` does nothing and
   `InputBackend.rumble` is the no-op it was before.
