# AND-40 — Flat cloud layer cost on the Pixel 8 Pro

## Automated, on the phone

Unplugged, on wireless adb, nobody using it (about 9 minutes, build included):

```
tools/herdr/build.sh android device --serial <wireless serial> \
  --tests com.pafoid.skate.android.CloudCostDeviceTest
```

The `[cloud-cost]` lines in the job's `logcat.txt` are the report. The run counts when most pairs are valid (the last
lines). A phone in use skips the test. Method and results: docs/android.md, "Flat cloud layer cost (AND-40)".

| Job | Device | Result |
|---|---|---|
| 20261222-114756-android-d6d7 | not charging, thermal 0, headroom 0.45 to 0.74 | Not used: the pause menu was open, so the game stood still |
| 20261222-120346-android-e301 | not charging, thermal 0 (1 at the very end), headroom 0.62 to 0.82 | 23 of 24 pairs valid: 0.52 ms GPU with half sky, 1.2 ms with all sky, 0.16 ms CPU |

## Falling Blocks re-run after its lint fix

Job 20261222-121401-android-e73c, Pixel 8 Pro: PASS, best 131 kept after the restart, no engine error, 119.9 fps
(p50 8.4, p95 10.4 ms). The phone was charging and at thermal status 1, so the fps is marked not valid.

After that run the "device in use" check moved from the test body to a `@Before` (lint: method length). That move
compiles but has not run on a device: the emulator try (20261222-122017-android-223b) failed at the install, its
package service was down.

## By hand

Nothing: no shipped behaviour changed, and no sample has a cloud layer yet.
