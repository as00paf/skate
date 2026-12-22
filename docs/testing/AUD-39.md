# AUD-39: Replay voices play WAV clips (testing)

## What changed

- `WavDecoder` (engine) streams WAV files: 8, 16, 24 and 32-bit integer PCM and 32-bit float, mono or stereo. It is the
  engine's only WAV reader: replays, live loading on desktop and Android, and the Sounds tab's lengths all use it.
- Replays and replay exports now play WAV sounds. Before, only OGG and MP3 were heard.
- 32-bit float WAVs now play correctly in the live game on desktop. They were read as integers, which is noise: 19 of
  the bundled `assets/Sounds/Skate` files (`ollie_fast*`, `concrete_grind_*`, `shoes_push_impact*`) are float.
- Scrubbing a paused replay, or playing it backwards and then forwards, starts the sounds again at the new time, for
  every format.

Loop points, start offset, slow motion and pause work as for OGG and MP3. Playing backwards is silent, for every format.
Other WAV formats (64-bit float, A-law, mu-law, ADPCM, more than two channels) are not played; the log names the file
and its format, once per file in a replay.

## Automated checks (headless)

```bash
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.audio.WavDecoderTest" \
  --tests "com.pafoid.skate.engine.audio.WavReplayTest" \
  --tests "com.pafoid.skate.engine.ecs.systems.AudioSystemReplayTest"
```

`WavReplayTest` records a scene that plays a bundled 16-bit mono, 24-bit stereo and float WAV, replays it and exports it
on the real OpenAL Soft loopback device. The replay and the exported WAV must each be at least half as loud as the live
sound.

## By hand

1. In the editor, open the Skate template's `MainScene`, press Play and do several ollies and grinds: the ollie and
   grind start and end sounds are clean, not bursts of static.
2. Once a replay can be exported (CLI-58, `docs/testing/CLI-58.md`), export a few seconds of that scene with sound and
   play the video: the rolling, ollie and grind sounds are heard in time with the picture.
