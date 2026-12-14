# AND-6: testing OpenAL Soft on Android

The checks are automated; step 3 lets you hear it on the phone.

1. `tools/herdr/build.sh android test --tests "com.pafoid.skate.android.audio.*"`: `AndroidAudioDeviceTest` (16 tests)
   passes on the JVM.
2. `tools/herdr/build.sh android device --tests com.pafoid.skate.android.OpenAlDeviceTest`: both tests pass on the
   emulator. The job's `logcat.txt` shows `[ALSOFT] (II) Initialized backend "oboe"` and
   `AAudioStreamBuilder_openStream() returns 0 = AAUDIO_OK`. The first build of a clean tree downloads OpenAL Soft and
   Oboe (about 3 MB) and compiles them for both ABIs, which takes a few minutes.
3. On the phone (volume up, no headphones needed):
   `tools/herdr/build.sh android device --serial 37301FDJG004HB --tests com.pafoid.skate.android.OpenAlDeviceTest#spatialSource_withReverb_plays`.
   You hear a short 440 Hz tone, about 0.4 s, slightly muffled (the low-pass on the source). The test passes. The test
   closes the device as soon as it stops the tone, so you hear little or none of the reverb's tail.
4. Desktop unchanged: `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.audio.*"` passes. The desktop still
   uses `LwjglAudioDevice` (`AudioDeviceTest.default_IsTheRegisteredLwjglDevice`).
