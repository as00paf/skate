# AND-9 — testing the Android audio decoder

Nothing to test by hand yet: the player app still runs `PlaceholderGame` and does not load sounds (the engine runtime on
Android waits on TLG-61). The checks are automated:

1. `tools/herdr/build.sh android test`: `WavReaderTest`, `PcmQueueTest` and `PcmStreamsTest` pass on the JVM.
2. `tools/herdr/build.sh android device`: on the emulator, `AndroidAudioDecoderTest` (5 tests) and
   `CookedTextureUploadTest.astc_everyLevel_matchesAstcDecode` pass, none skipped. The ASTC test is skipped only on a
   GPU without ASTC 4x4. The emulator has it.
3. To rebuild the fixture: `python3 android/tools/make_vorbis_fixture.py android/src/androidTest/assets/audio/noise-22050-stereo.ogg`
   writes the same bytes (deterministic); `git status` shows no change.
