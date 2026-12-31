# ANI-89: is a cheaper replay pose capture worth it?

**No, with the JIT it would save at most 0.05 ms a frame at 60 fps.** The bar was 0.1 ms, so the code is unchanged.

Feature Showcase on the desktop, 2026-12-30: 120 s of play at 60 steps a second, 30 captures a second. A capture recorded
44 skeletons (2280 bones); on average 16 of them had changed since the capture before.

| `PoseTrack.capture` | One capture | Averaged over 60 fps frames | Saved a frame |
|---|---|---|---|
| Today | 0.165 ms | 0.082 ms | |
| Copy the last values of skeletons that did not change | 0.109 ms | 0.055 ms | 0.028 ms |
| Store the bone matrices, invert only in playback | 0.081 ms | 0.040 ms | 0.042 ms |
| Both | 0.075 ms | 0.037 ms | **0.045 ms** |
| Only walk the scene and reserve the records, no poses | 0.050 ms | 0.025 ms | 0.057 ms |

- At 30 fps every frame captures, so doing both would save 0.09 ms of a 33 ms frame.
- Storing matrices takes 12 floats a bone instead of 10, so the same replay needs about 20 % more memory. Copying unchanged
  skeletons relies on every writer of a pose calling `markPaletteDirty`.
- Not measured: a phone, whose release build may be slower than this desktop. Builds without the JIT pay much more
  (QA-96.md), but players do not get those.

## How it was measured

A temporary GPU-lane test, not committed, ran `ReplayOps.export` on a new Feature Showcase with a timer around
`PoseTrack.capture`. The five variants took turns, one per capture, in the same JVM: 720 captures each. The times are means
of the second minute. Other builds shared the machine, so single captures vary a lot (today's median: 0.162 ms, fastest quarter
under 0.110 ms).
