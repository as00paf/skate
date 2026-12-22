# AUD-38: Replay audio track and offline loopback mix (testing)

What this slice adds is engine API with no screen of its own yet: the Replay screen (GUI), the video export loop
(REN) and the `replay.export` CLI operation call it later. There is nothing to click in the editor or the game for
this slice; the checks below are the whole test.

## What it does

- `AudioSystem.replayTrack` is a replay track. Each recorded frame keeps the listener, the active reverb and every voice
  heard: clip, source entity, gain, pitch, position, low-pass, reverb send and the offset into the clip (a music
  voice's stream position). A new voice id is a play, a missing one a stop.
- In replay mode (`scene.replay` set) `AudioSystem` holds the live voices and plays the recorded ones at the replayed
  time: slow motion lowers the pitch, pause holds the voices, reverse is silent, a seek restarts every voice at its
  recorded offset. Leaving replay mode resumes the live voices where they were.
- `OfflineAudioMixer` runs an `AudioEngine` on an OpenAL Soft loopback device (`ALC_SOFT_loopback`), 48 kHz stereo
  float, and renders into memory. The game's mixer, spatialisation and EFX are used.
- `ReplayAudioExporter.export` (pass 1) steps the audio track over the export grid (`inTime + k / fps`), renders
  each frame's samples (`floor((k+1)·rate/fps) - floor(k·rate/fps)`) and writes them to a WAV. While it runs the live
  output is muted (`AudioSystem.muteOutput()` / `AudioEngine.muteOutput()`), and it can be cancelled.

## Automated checks (headless)

```bash
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.audio.replay.*" \
  --tests "com.pafoid.skate.engine.audio.StreamingPlayerOffsetTest" \
  --tests "com.pafoid.skate.engine.ecs.systems.AudioSystemReplayTest" \
  --tests "com.pafoid.skate.engine.audio.LwjglLoopbackTest"
```

Expected: all green, none skipped on Windows. `LwjglLoopbackTest` opens the real OpenAL Soft loopback device (no
sound card needed). It checks that a playing voice is mixed into memory, that silence renders as zeros, and that the
loopback context is never left current. Where the OpenAL natives do not load it is skipped, not failed.

| Acceptance | Test |
|---|---|
| Audio track with play, stop and parameter events (clip, entity, volume, pitch, position) plus the music stream position | `AudioReplayTrackTest`, `AudioSystemReplayTest.capture_RecordsEachPlayingVoiceAsHeard`, `StreamingPlayerOffsetTest` |
| Replays in replay mode | `AudioSystemReplayTest.replayMode_*`, `aPausedReplay_*`, `ReplayVoicePlayerTest` |
| Desktop offline mixing through `ALC_SOFT_loopback` | `LwjglLoopbackTest` |
| Pass-1 audio to WAV on the export time grid | `ReplayAudioExporterTest.oneSecondAt30Fps_IsExactlyOneSecondOfAudio`, `WavWriterTest` |
| Live device muted during export | `ReplayAudioExporterTest.theLiveOutput_IsMutedWhileExporting`, `AudioSystemReplayTest.muteOutput_*` |
| Exported audio length within one frame of the video | `ReplayAudioExporterTest.audioLength_MatchesTheVideoWithinOneFrame`, `AudioTimeGridTest` (10 minutes at 24/30/60 fps drift less than one sample) |

## By hand, once the Replay screen and the video export exist

1. Play the Skate template's MainScene for 20 s with music on, rolling and grinding.
2. Pause, open **Replay**: the live sounds stop, the replay's rolling, grind and music are heard in sync with the
   picture. Set 0.5x: the sounds play at half pitch. Pause the replay: silence. Scrub back and play: the sounds pick
   up from the new time.
3. Close the Replay screen: the music and loops continue from where the game was paused.
4. Export a 10 s clip: the game is silent during the export; the file's audio lasts as long as its video and matches
   it.

Not run by the agent: the steps above need the Replay screen and the exporter, which other slices build.
