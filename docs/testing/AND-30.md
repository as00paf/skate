# AND-30: device scenario runs log the phone's state and refuse fps when it is busy

A scenario file now plays on the device (`DeviceScenarioTest`). The result shows the phone's state (charging, thermal
status, battery saver, the app in front) beside the frame rate. Charging now counts as busy, like a throttled phone:
a run while charging says `fps not valid: charging (unplug it: wireless adb)`, and its `fpsLow1` check is skipped.
The Showcase fps record follows the same rule (`Showcase fps not valid: ...`).

## Automated

- `tools/herdr/build.sh android test`: `DeviceScenarioReportTest` (scenario parsing, the report lines, the
  charging verdict, log checks, 1% low) and `FpsPreconditionsTest` (charging is a problem; the cool-down wait ends at
  once on it).
- `tools/herdr/build.sh android device --tests com.pafoid.skate.android.DeviceScenarioTest`: plays the bundled
  `scenarios/showcase.scenario.json` (15 s, `fpsLow1` 15) on the emulator. In the job's `logcat.txt`, search for
  `[device-scenario]`. The emulator reports AC charging, so expect:
  - `device: charging yes, thermal status max 0, battery saver off, in front com.pafoid.skate.player, GL ES 3.0, ...`
  - `fps: ... ; fps not valid: charging (unplug it: wireless adb); GL ES 3.0 (not 3.2 hardware)`
  - `check fpsLow1 >= 15.0: skipped (fps not valid)` and `check noErrors: pass`; the test passes.
  The agent ran this (jobs `20261217-210453-android-8ed7`, `20261217-211446-android-222d`).

## By hand (phone; not run by the agent)

1. Phone plugged in by USB, battery saver off. Run
   `tools/herdr/build.sh android device --serial <usb serial> --tests com.pafoid.skate.android.DeviceScenarioTest`.
   Expected: `device: charging yes, ...` and `fps: ...; fps not valid: charging (unplug it: wireless adb)`, with
   `check fpsLow1 >= 15.0: skipped (fps not valid)`.
2. Unplug it and run the same test on wireless adb (`--serial <ip>:<port>`), phone cool. Expected: `charging no`,
   `fps valid`, and `check fpsLow1 >= 15.0: pass` (or `FAIL: fps.low1 ... < 15.0`, a real failure).
3. Turn battery saver on and run it again. Expected: `battery saver on` in the device line and
   `fps not valid: battery saver on`.
4. While it runs, open another app. Expected: `in front <package>` and `fps not valid: <package> in front instead of
   com.pafoid.skate.player`.

Running your own scenario file from the host (`build.sh android device --scenario <file>`) needs the builder side
(TLG); until then the test reads the `scenario` instrumentation argument, a path on the device.
