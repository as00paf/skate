# AND-39 — Replay video export on Android: how to test

The first section runs an export from the pause menu of the Feature Showcase by itself and leaves the MP4 on the PC. The
second one is by hand, in a game that records replays.

## Export a video and watch it

1. Turn on the phone's wireless debugging, unplug the phone, close every app and stop any music. A phone that is
   charging or in use skips the tests.
2. In a shell at the repository root, run:

   ```
   tools/herdr/build.sh android device --serial <wireless serial> \
     --tests com.pafoid.skate.android.VideoExportDeviceTest \
     --tests com.pafoid.skate.android.ReplayExportDeviceTest \
     --tests com.pafoid.skate.android.OpenAlDeviceTest
   ```

   `<wireless serial>`: see docs/android.md, "Building: the builder's Android lane". Expected: 6 tests run, 0 failures,
   0 skipped. The game opens on the phone, plays, opens the pause menu and the Replay screen, exports, and closes.
3. On the PC, open the folder
   `android/build/outputs/connected_android_test_additional_output/debugAndroidTest/connected/<phone>/`. It holds two
   MP4 files.
4. Play the file whose name starts with the showcase's name in a video player. Expected: 3 to 4 s, 1920 x 1080, 30 fps, the
   showcase scene the right way up, moving smoothly, with its sound.
5. Play `skate-export-test_main-scene_<date>.mp4`. Expected: 1.5 s, a green band on top, red and blue halves below that
   swap every frame (it flickers), silence for 0.5 s, then a steady tone.
6. On the phone, open Files > Videos. No video from these tests is left.

## By hand, on a phone

1. In the editor, create a project from the **Skate** template, export it for Android and install the APK.
2. Play for about ten seconds, then open the pause menu (the phone's back gesture or the gamepad's Menu button).
3. Choose **Replay**, then **Export video**, then **Share**. The percentage rises; **Cancel** goes back to the presets.
4. **Video saved** shows the file name. Open Files > Videos or Photos: the video is in the folder `Movies/<game>`, plays
   with sound, and does not show the Replay screen.

## What the tests cover

| Test | Checks |
|---|---|
| `VideoExportDeviceTest` | an MP4 in `Movies/<Game>/`, hidden until published: codecs, size, frame count and times, colours and orientation of decoded frames, length and start of the sound; 20 cancelled exports and one crashed export leave nothing |
| `ReplayExportDeviceTest` | 3 to 4 s of the running showcase recorded, then exported with its sound at the Share preset by pressing Replay, Export video and Share in the pause menu |
| `OpenAlDeviceTest.loopback_*` | a tone mixed into memory; the live context stays current |
| `AndroidVideoStoreTest` (JVM) | names, publishing, cancelling, an empty file, leftovers against a running export, a full disk |
| `TrackGateTest`, `VideoFitTest`, `MediaCodecEncoderProviderTest`, `AndroidAudioDeviceTest` (JVM) | sample order before both tracks are known, sizes for limited encoders, registration, the loopback calls |
| `VideoEncodersTest` (JVM) | the platform's encoder is chosen before MJPEG |

## Results

| Job | Device | Result |
|---|---|---|
| 20261222-152846-android-cc4e | Pixel 8 Pro, free, not charging | The encode test passed: MP4 in `Movies/<Game>/`, 1280 x 720, 45 frames, sound, colours and orientation right. The cancel test crashed the process: the codec was released while its last buffer was being written. Fixed since (`VideoTrackEncoder.awaitOutput`) |
| 20261222-162651-android-9be5, 20261222-164745-android-e230, 20261222-173318-android-0f39 | Pixel 8 Pro | Nothing ran: the phone was no longer on wireless adb |
| 20261222-181422-android-f370 | Pixel 8 Pro, playing audio | 3 passed (`OpenAlDeviceTest`, with the loopback sound), 3 skipped (both export classes): the phone was in use. `OpenAlDeviceTest` had no such check and played its tone of under a second; it has one since |
| 20261222-144426-android-bee6, 20261222-170755-android-0f2b | emulator | Nothing ran: its package service was down, so the app did not install |
| 20261222-190901-android-c636 | emulator, restarted | `VideoExportDeviceTest` passed, both tests: the sound starts at 0.49998 s for 0.5 s expected, and the cancelled and crashed exports leave nothing. The showcase export timed out before it opened the Replay screen, with a 4 s recording buffer |
| 20261222-195059-android-0f25 | emulator | The showcase export passed with a 20 s buffer: 90 frames at 1920 x 1080 and 3.0 s of sound, saved 14 s after Share was pressed. The recording held only 21 frames, as the emulator is slow. `OpenAlDeviceTest`: 1 passed, 2 skipped, as the sound of the test before was still playing; the tests now wait for it to end |
| 20261222-201045-android-1649 | emulator | The whole command above: 6 passed, 0 skipped. The showcase export again gave 90 frames at 1920 x 1080 and 3.0 s of sound |

The MP4 of the first run, read on a PC with ffprobe and ffmpeg: H.264 High, BT.709 limited range, 45 frames, AAC-LC
stereo. Its sound was 43 ms late (the AAC encoder's own 2048 samples); `SoundClock` now drops them. The same packets
dropped from that file with ffmpeg put the sound on time.

**Still to run:** the export tests on a free phone with the merged code. The phone has not run the fixed cancel or the
showcase export; the emulator has. Nothing from the earlier runs is left on the phone (checked in its last run).

## Limits

- Leaving the app pauses an export; it goes on when the app returns. If Android closes the app, the next start deletes
  the unfinished video.
- Not run by the agent: the steps by hand, a full disk on a real phone (simulated), a phone whose
  encoder does not support 1080p (simulated).
