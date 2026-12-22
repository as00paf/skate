# AND-20 manual test: the Feature Showcase holds 30 fps on a GL ES 3.2 phone

Branch: `agents/android`. The checks run through the build queue, from the repository root in WSL. The phone is the
Pixel 8 Pro on wireless adb (`<ip>:<port>`); use that form as `<wireless serial>`, because adb also lists the phone under its mDNS name.
The debug player shows over the lock screen and turns the screen on, so the phone may stay locked and unplugged.

## A. The frame rate record (run by the agent)

1. `tools/herdr/build.sh android device --serial <wireless serial> --tests com.pafoid.skate.android.ShowcasePlayerTest`
   Expected: exit 0, `tests: 1 run, 0 failures`. The test fails below 30 fps on GL ES 3.2 hardware.
2. Open the job's `logcat.txt` (path printed by the command) and search for `SkateGles: Showcase`:
   - `Showcase fps: ... avg`: 30 or more. The agent's runs gave 33.9 and 32.8, frame p50 about 28 ms and p95 about 38 ms.
   - `Showcase device:` should show `frame hint session true`. A `thermal status` of 2 or more means a hot phone, and
     that run cannot be compared with the others.
   - `Showcase update`: ShadowPass about 6 ms CPU and 8 ms GPU.
3. The same test then pauses, stops and replaces the GL context, and checks the scene comes back each time (lines
   `Showcase frame after a pause`, `... after a stop (new window)`). No `The game stopped` and no `OutOfMemoryError`.

## B. By hand on the phone (not run by the agent)

4. Install and play the exported Showcase APK (`skate export <FeatureShowcase project> --out <folder> --target android`,
   then `adb -s <wireless serial> install <apk>`), or launch the player installed by step 1.
   - Play for two minutes with a gamepad and without touching the screen. Expected: the screen does not dim or sleep.
   - Near the Showcase's point lights, move a character or a physics object. Expected: its shadow follows, possibly
     a frame or two behind on some sides (each light's six faces refresh over three frames). Moving the light itself
     updates every side at once.
   - Lock the phone and unlock it. Expected: a release export stays behind the lock screen as normal apps do. Only
     the debug player shows over it.

## C. Desktop unchanged

5. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.*" --tests "com.pafoid.skate.engine.animation.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0. The desktop keeps an unlimited local shadow budget and 5 fixed steps, so its frames are unchanged.
