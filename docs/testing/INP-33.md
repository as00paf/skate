# INP-33: Input action recorder: how to test

INP-33 adds an engine API with no UI of its own: `InputSystem.recording` (`ActionRecording`) records the
resolved actions each frame into an `InputActionRecorder`, whose `toTimeline(TimelineClock.FRAME | SECONDS)`
gives an `InputTimeline`, and `InputTimeline.toJsonl()` writes the take in the existing timeline format.
The human-facing button is EDT-204 (Play-toolbar recorder); test the whole flow there.

## Automated (run by the agent)

- `InputActionRecorderTest`: device input (held key, one-frame tap, analog stick ramp, key held at the end)
  is recorded, written to JSONL, parsed and played back through `InputTimelinePlayer`; the replay gives the
  same value, down state and press edge for every action on every frame, for frame keys (also at another dt)
  and second keys (uneven dt).
- `InputSystemTimelineTest.InputSystem_RecordingReplaysAsTheSameActionStream`: `InputSystem.recording`
  records a timeline-driven session of a project action set, and the take replays through `playTimeline` as
  the same stream.

## Manual

Nothing to test by hand until EDT-204 lands. Known limits, for the EDT-204 tester:

- A replay matches values; down state comes from the value (|value| >= 0.5), so a trigger bound past its
  own press point below 0.5 replays as not down.
- Second keys (`t`) are stored as 32-bit floats: exact to the frame for takes up to about 30 minutes.
