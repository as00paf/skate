# AND-43: per-pixel shadow depth and world text CPU on a phone

**All within their limits.** Pixel 8 Pro, 2244 × 1008, GL ES 3.2, 2026-12-30: wireless adb, not charging, thermal 0, every
pair valid.

| What | Measured | Limit | Job |
|---|---|---|---|
| World text, CPU, not debuggable | **0.15 to 0.16 ms** once warm, 0.18 ms in the first round | 0.2 ms | `20261230-195626-android-3c9b` |
| World text, GPU | 0.21 to 0.22 ms | 0.3 ms | the same |
| Shadow depth per pixel, extra GPU, 4 km floor | **+0.08 ms** (0.10 to 0.18) by the pass timer; +0.02 and +0.06 ms for one pass between `glFinish` | 0.5 ms | `20261230-202948-android-88ea` |
| Shadow depth per pixel, extra GPU, the showcase's own view | none | 0.5 ms | the same |

The world text figure over budget in AND-42 (0.29 to 0.32 ms) came from the debuggable build. No fix is needed.

In the showcase's own view no mesh is within the 30 m that a phone draws shadows for, so that row says little: the floor is
the real case. The cascade was redrawn every frame.

![The floor with per-vertex and with per-pixel depth](AND-43/floor.jpg)

Left the old per-vertex clamp, where part of the floor lies in its own shadow. Right the per-pixel depth: the floor is lit
and only the box casts a shadow.

## Flat clouds again

`CloudCostDeviceTest`, debuggable as in AND-40, job `20261230-201737-android-7faa`, 24 of 24 pairs valid:

| View | Cloud pass GPU (AND-40) | One draw, default coverage (AND-40) | Cloud pass CPU (AND-40) |
|---|---|---|---|
| Scene | 0.41, 0.42 ms (0.33 to 0.35) | 0.36, 0.42 ms (0.38 to 0.39) | 0.17, 0.21 ms (0.16) |
| Horizon | 0.65, 0.69 ms (0.52) | 0.55, 0.79 ms (0.54 to 0.65) | 0.16, 0.18 ms (0.16) |
| All sky | 1.79, 1.64 ms (1.16 to 1.22) | 0.73, 0.66 ms (0.59 to 0.64) | 0.18, 0.18 ms (0.16) |

`PassCostBench` measures as before. The pass timer reads 20 to 50 % higher than in AND-40, the pass alone about the same or
slightly more. The cloud shaders changed since (REN-137 to 139) and the clock now stands at 9:00; which of the two it is,
was not looked into.

**The debuggable build runs the showcase much slower than it did.** Frames took 50 to 68 ms in this run, against 17 to 41 ms in
AND-40. Nearly all of it is the CPU's update. The build that is not debuggable took 20 ms for the scene view on the same
evening. The showcase has grown since; the cause was not looked into. Compare frame times only between runs of one kind of build.

## Runs not used

| Job | Why |
|---|---|
| `20261223-182238-android-8712` | skipped: audio playing |
| `20261223-185400-android-8377` | skipped: the phone was locked |
| `20261230-195626-android-3c9b`, shadow part only | the test had switched only the terrain's shadow program, so both modes drew the floor with per-pixel depth. It now shows the floor first, and stops if no mesh program is found |

## Before a run

Unlock the phone, leave its screen on, stop any audio, close picture-in-picture, go to the home screen and unplug it.
Set the screen timeout to 30 minutes: the build and the install come before the first test, and the pass cost tests skip a
phone that is asleep, locked, charging or in use; they do not wake or unlock it. "Stay awake" in the developer options
does not help, because it only works while charging.

A job passes when its tests were skipped: look for `skipped` in its result, and for `valid pairs` in its logcat.

Two tests were adapted on 2026-12-30, because the showcase changed after they were written. `WorldTextCostDeviceTest`
turns off the showcase's own signs, or they would be in the figures and fail its last check. `CloudCostDeviceTest` turns
off cloud shadows, which did not exist when AND-40 was measured.

All the pass cost tests hold the showcase's clock at 9:00. Its day lasts 5 minutes, so a run used to pass through a night
without sun: the runs of AND-40 and AND-42 did.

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
