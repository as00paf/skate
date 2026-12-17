# AND-27: device fps runs check the phone's state

The Showcase frame-rate check only counts a run made with the phone at thermal status 0, battery saver off and the
player in front. Any other run logs why it does not count and skips the 30 fps check. It does not fail.

## Automated

- `tools/herdr/build.sh android test --tests "com.pafoid.skate.android.FpsPreconditionsTest"`: the precondition
  logic on the JVM (reasons, cool-down wait, a run's samples, the `dumpsys` parser).
- `tools/herdr/build.sh android device --serial 37301FDJG004HB --tests com.pafoid.skate.android.ShowcasePlayerTest`:
  in the job's logcat, look for `Showcase fps run valid ...` or `Showcase fps run invalid: <reasons>`.

## By hand (phone)

1. Phone cool and unplugged, battery saver off. Run the device command above. Expected: `Showcase fps run valid`,
   and the test passes only if the fps line shows 30 fps or more.
2. Turn battery saver on and run it again. Expected: `Showcase fps preconditions not met before launch: battery saver
   on`, then `Showcase fps run invalid: battery saver on`. The test does not fail on the fps check.
3. Battery saver off. Run the test twice in a row, so the phone is still warm. Expected: the setUp waits (up to 3 min)
   for thermal status 0 before it launches. If the phone heats up during the record, you see
   `Showcase fps run invalid: thermal status reached 1 (throttled; 0 needed)`.
4. Start the run, and while the 15 s record is running, open another app (a notification, for example). Expected:
   `Showcase fps run invalid: <package> in front instead of com.pafoid.skate.player`. The pause/stop checks that
   follow may then fail, because the player left the front.
