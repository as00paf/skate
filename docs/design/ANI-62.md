# ANI-62: Cutscenes (sequencer)

Design note. **Status: approved.** Slices a–e landed.

## 1. Goal

A game author builds a **cutscene**: a timeline of tracks that drive the camera, animation, audio and game events, plays
it from a script or a trigger, and the player can **skip** it. It must work for any game, headless (CLI/MCP) and in the
exported game.

## 2. Model (`engine/animation/cutscene`)

- `Cutscene(name, duration, tracks)`: pure data, serialisable.
- `CutsceneTrack`: a list of `CutsceneKey(time, ...)` sorted by time. Kinds:
  - `CameraTrack`: keys of position, rotation, fov; linear/smooth interpolation; targets a camera object.
  - `AnimationTrack`: keys `(time, objectId, clip)` start a clip on an Animator.
  - `AudioTrack`: keys `(time, objectId, clip, volume)` play a sound.
  - `EventTrack`: keys `(time, eventName, payload)` fire an event on the engine event system.
- `CutscenePlayer`: `play`, `update(dt)`, `skip`, `isPlaying`. It fires each key once when time crosses it. The sink
  (`CutsceneSink`) is the only thing that touches the engine, so the player is testable without a scene.
- **Skip** jumps to the end: every key not yet fired is fired in order (so state set by events and animations ends
  correct), camera ends at its last key, then `onFinished(skipped = true)`. Keys flagged `skippable = false` are never
  dropped. Play can be made non-skippable.

## 3. Slices

| Slice | Content |
|---|---|
| a | Model, `CutscenePlayer`, skip semantics, unit tests (this commit) |
| b | `CutsceneComponent` (ECS, serialised in the scene, `autoPlay`, `skippable`), `CutsceneSystem` binding `CutsceneSink` to the Animator, AudioSystem, camera and EventSystem; input blocking while playing, skip action |
| c | Editor: timeline window (tracks, key add/move/delete via `Command`s, scrub preview), strings EN+FR, tooltips |
| d | CLI/MCP parity (rule 15): a cutscene is authored with `editor.inspector.set` (field `cutscene`) and played with `editor.play` using `autoPlay` or the `cutscene.play` / `cutscene.skip` actions in the input timeline; no operation of its own |
| e | Feature Showcase entry (rule 9): a short camera fly-by with an animation, a sound and an event, skippable |

## 4. Decisions

- Keys are seconds, not frames, so playback is frame-rate independent.
- Event payloads are strings; games parse them.
- A large `dt` fires all crossed keys in one update, in time order across tracks (ties: track order).

## 5. Notes

- Input blocking is left to games: `CutsceneComponent.playing` is readable by scripts, and `CutsceneEvents.Finished` signals the end.
- Rotation keys are Euler degrees lerped linearly, like `Transform.rotation`.
