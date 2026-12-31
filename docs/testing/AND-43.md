# AND-43: per-pixel shadow depth and world text CPU on a phone

**Not measured yet.** Both attempts on the Pixel 8 Pro (2026-12-23, wireless adb, not charging, thermal 0) skipped before
the player started:

| Job | Why it skipped |
|---|---|
| `20261223-182238-android-8712` | audio playing |
| `20261223-185400-android-8377` | the phone was locked |

## Before a run

Unlock the phone, leave its screen on, stop any audio, close picture-in-picture, go to the home screen and unplug it.
Set the screen timeout to 30 minutes: the build and the install come before the first test, and the pass cost tests skip a
phone that is asleep, locked, charging or in use; they do not wake or unlock it. "Stay awake" in the developer options
does not help, because it only works while charging.

A job passes when its tests were skipped: look for `skipped` in its result, and for `valid pairs` in its logcat.

Two tests were adapted on 2026-12-30, because the showcase changed after they were written. `WorldTextCostDeviceTest`
turns off the showcase's own signs, or they would be in the figures and fail its last check. `CloudCostDeviceTest` turns
off cloud shadows, which did not exist when AND-40 was measured.

## Shadow pass and world text, without the debuggable flag

The device lane installs the debug build. `:android` does not shrink its code, so for Kotlin the debuggable flag is the
difference from a release build. Add this line to the `android { }` block of `android/build.gradle.kts` for the run, and
do not commit it:

```
buildTypes { debug { isDebuggable = false } }
```

```
tools/herdr/build.sh android device --serial <wireless serial> \
  --tests com.pafoid.skate.android.WorldTextCostDeviceTest \
  --tests com.pafoid.skate.android.ShadowCostDeviceTest
```

The `running at` line of the logcat must end with `debuggable false`.

- `[text-cost]`: budget 0.2 ms CPU.
- `[shadow-cost]`: "off" is the old per-vertex clamp, "on" the per-pixel depth, for the showcase and for a 4 km floor. The
  cascade is redrawn every frame in both, so the difference is the most a frame can pay. Limit: 0.5 ms extra.
- `[shadow-shot]`: `FLOOR-per-pixel` must show a lit floor with only the box's shadow; `FLOOR-per-vertex` shows the
  old fault.

## Flat clouds, after the move to `PassCostBench`

On the unchanged debug build, to compare with the AND-40 table in docs/android.md:

```
tools/herdr/build.sh android device --serial <wireless serial> --tests com.pafoid.skate.android.CloudCostDeviceTest
```
