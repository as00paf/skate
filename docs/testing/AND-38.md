# AND-38 — Falling Blocks (SMP-40) on the Android device

## Automated, on the Pixel 8 Pro

```
tools/herdr/build.sh android device --serial <wireless serial> \
  --tests com.pafoid.skate.android.FallingBlocksDeviceTest
```

The test packs Falling Blocks into the test APK and plays it by touch (see docs/android.md, "Falling Blocks on the device"). In the
job's `logcat.txt`, the `[falling-blocks-device]` lines are the report and `[falling-blocks-shot]` lines hold nine screenshots (base64
JPEG, one file per name once the chunks are joined): `1-menu` to `9-menu-after-restart`.

Results, 2026-12-21, debuggable build, 2244x1008, GL ES 3.2 (Mali), wireless adb:

| Job | fps (15 s, in game) | p50 / p95 | Device | Result |
|---|---|---|---|---|
| 20261221-140834-android-209e | 120.0 | 8.3 / 10.1 ms | thermal 0, headroom 0.61, power save off, not charging, 87% | PASS: best 171 after restart |
| 20261221-143458-android-3bdd | 120.0 | 8.3 / 9.7 ms | thermal 0, headroom 0.66, power save off, not charging, 84% | PASS: best 129 after restart |

Both runs had YouTube playing in a picture-in-picture window over the game (seen in the screenshots), so the phone was
not idle. Falling Blocks still holds the 120 Hz panel's rate. Since AND-38, `FpsPreconditions` marks such a run "fps not
valid"; the two runs above were measured before that check.

Menu shown 2.8 s after the launch, the splash gone at 4.6 s. No engine error, no crash.

## By hand, on a phone

1. Install a Falling Blocks export: `skate sample falling-blocks --dir <dir>`, then `skate export <dir>/FallingBlocks --out <out> --target
   android` and install the APK (or the editor's export).
2. Launch it: the "Made with Skate" splash for about 2 s, then the menu (FALLING BLOCKS title, PLAY focused, TOUCH CONTROLS
   OFF, QUIT, BEST SCORE 0, pieces drifting on the right).
3. Tap TOUCH CONTROLS: it reads ON. Tap PLAY: the game with six buttons (LEFT, RIGHT, DOWN bottom left; ROTATE, DROP
   bottom right; PAUSE top right).
4. Tap each: LEFT/RIGHT move the piece, ROTATE turns it, DOWN moves it a row, DROP drops it (the score rises),
   PAUSE shows PAUSED and a second tap resumes.
5. Tap DROP until the stack reaches the top: GAME OVER, then the game-over screen with NEW BEST SCORE!. Tap MAIN MENU:
   BEST SCORE shows the score.
6. Close the app (swipe it away from recents) and open it again: BEST SCORE and TOUCH CONTROLS ON are kept.

Not run by the agent: step 6 as a real process kill (the test closes the activity and starts a new engine in the same
process, which reads the save back from disk), and a gamepad.
