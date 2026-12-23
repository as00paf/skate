# AND-42: world text cost on a phone, and very large shadow casters on GL ES

## Very large objects in their own shadow

Confirmed and fixed. On a GL ES device without `EXT_depth_clamp` (the Pixel 8 Pro is one), a 4 km floor was entirely in
its own sun shadow. Cause and fix: docs/android.md, "Depth clamp without the extension (AND-42)".

```
tools/herdr/build.sh gpu --tests "com.pafoid.skate.engine.render.rhi.gles.GlesLargeCasterShadowGpuTest"
```

The test draws a 4 km floor and a box, with casting on and off, under the sun and under a spot light, on OpenGL and on GL
ES 3.2 and 3.0 without the extension. Images: `build/and42/`.

| Sun, share of the frame darkened by the casters | Before | After |
|---|---|---|
| OpenGL | 0.4% (the box's shadow) | 0.4% |
| GL ES 3.2 and 3.0 | **100%** | 0.4%, every pixel as OpenGL |

The spot light view was already right before the fix.

## World text cost

Pixel 8 Pro, unplugged, idle, thermal 0, job `20261223-124659-android-2fa3`, 30 labels of 15 characters:

| | Measured | Budget | |
|---|---|---|---|
| GPU | 0.26 to 0.29 ms | 0.3 ms | within |
| CPU | 0.29 to 0.32 ms (0.42 ms in the first round) | 0.2 ms | **over**, on a debuggable build |

Method and rounds: docs/android.md, "World text cost (AND-42)". To repeat it (about 6 minutes on the phone, unplugged, on
wireless adb, nobody using it; a phone in use or charging skips the test):

```
tools/herdr/build.sh android device --serial <wireless serial> \
  --tests com.pafoid.skate.android.WorldTextCostDeviceTest
```

## By hand, on a phone

Export and play a scene with a floor of several hundred metres and a sun that casts shadows: the floor is lit, and only
the objects on it have shadows.

## Not run by the agent

- The shadow fix by eye on a phone, and its cost there: the shadow pass now writes its depth in the fragment stage.
- `CloudCostDeviceTest` after its measuring code moved to `PassCostBench`: it compiles, and `WorldTextCostDeviceTest` ran
  the shared code on the phone.
