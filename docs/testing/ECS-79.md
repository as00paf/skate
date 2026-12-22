# ECS-79: Replay recording, ring buffer, tracks and replay mode (REN-130a)

This slice is engine API only. Nothing in the editor or a game uses it yet: the Replay screen (REN-130j), the Skate
template's recorder (REN-130i) and Project Settings › Replay (REN-130k) come later. Until then the checks are the
unit tests below; there is no window to look at.

## What it adds

- `engine/ecs/replay`: `ReplayRecorder` (records the running scene at 30 Hz by default, last in the frame),
  `ReplayBuffer` (preallocated ring), the `ReplayTrack` API (`capture` / `apply(a, b, alpha)` /
  `enterReplay` / `exitReplay`), `TransformTrack` and `LifecycleTrack` keyed by entity GUID, `ReplayPlayback`
  (time, speed 0.25x to 2x, reverse, seek, in and out marks), `ReplayPlayer` and `SystemManager.addReplay()`.
- `System.runsInReplay` (default: `runsWhilePaused` or the render phase) and replay mode in `SystemManager`: set
  `scene.replay = recorder.playback()` to enter, `scene.replay = null` to leave. Only replay systems run, no fixed
  step runs, and leaving restores the live state.
- `EngineStats.replayBytes`: bytes of the replay buffer.

## Check it

```bash
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.replay.*" \
  --tests "com.pafoid.skate.engine.ecs.systems.SystemManagerReplayTest"
```

Expect every test green, among them:

| Test | Shows |
|---|---|
| `ReplayBufferTest.ReplayBuffer_WrapKeepsTheNewestFramesAndPlaysTheOldest` | the ring wraps and the oldest kept frame plays back |
| `ReplayBufferTest.ReplayBuffer_RecordingDoesNotAllocatePerFrame` | recording 500 entities allocates under 64 bytes per frame |
| `TransformTrackTest.*` | interpolation, static entities and children cost nothing, seeking both ways, exact restore |
| `LifecycleTrackTest.*` | spawned entities hidden before their spawn, stand-ins for destroyed ones, restore on exit |
| `SystemManagerReplayTest.*` | replay mode runs only replay systems (even paused), no fixed steps, exit restores |
| `ReplaySkateSceneMemoryTest` | 60 s of a Skate-shaped scene (about 1 100 entities, debris) under 64 MB |

## Not covered here

- Destroyed entities show in replay only if the game gives `LifecycleTrack.spawner` a way to rebuild them (a prefab
  spawner is a later GPL/AST slice); otherwise `LifecycleTrack.missingEntities` counts them.
- `ReplayIgnored` tagging, pose, particle, audio and camera tracks belong to the later slices.
