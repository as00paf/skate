# AND-46: trails on meshes on a phone

**Not measured on a phone yet.** Slice 158h of docs/design/REN-158.md. The question: are the mobile settings (1024 window,
3 reads a pixel) right, or should the phone use other ones?

## The run

`MeshTrailCostDeviceTest` puts a snow mesh with the grooves of six racers in front of the camera, in the showcase, with every
other object hidden. The mesh fills the screen, which is the worst case for the shading. Three settings:

| Name | Window | Reads a pixel |
|---|---|---|
| `OFF` | | the mesh takes no trails |
| `MOBILE` | 1024 texels (51 m) | 3 |
| `FIVE_READS` | 2048 texels (102 m), as on the desktop | 5 |

The engine sets the reads from the window, so the last two differ in both. Everything the still camera sees lies inside
both windows, so on the GPU the reads are the difference.

Six rounds, each after a 30 s pause, each with eight 2.5 s blocks (off, on, on, off, twice):

- `TRAILS`: `MOBILE` against `OFF`. The price of trails.
- `READS`: `FIVE_READS` against `MOBILE`. What the mobile setting saves.
- `RIDE`: `MOBILE` against `OFF` at 25 m/s, with grooves pressed each frame. Adds the uploads. The test presses the
  grooves itself, so the rays of `TrailStampSystem` are not in the figures.

Prepare the phone as in docs/testing/AND-43.md. The same build without the debuggable flag serves both.

```
tools/herdr/build.sh android device --serial <wireless serial> \
  --tests com.pafoid.skate.android.MeshTrailCostDeviceTest
```

- `[trail-cost]`: `GeometryPass gpu ms` per round, and `one geometry pass` between `glFinish` calls for each setting.
- `[trail-shot]`: each setting, the whole screen at a third of its size and its middle (`-close`) at full size.

## What decides

REN-158 estimated about 1.2 ms for 3 reads and 2 ms for 5.

- `MOBILE` near its estimate or below: the settings stay.
- `FIVE_READS` costs less than 0.3 ms more and looks better in the close shots: use 5 reads on phones too.
- `MOBILE` clearly over 1.2 ms, or `RIDE` far over `TRAILS`: a task for REN with the figures.

## Checked without a phone

The same scene on the desktop's GL ES 3.2 backend, at 1600 × 720: the snow fills the view, both settings show the grooves,
`OFF` shows none, and riding presses new ones, with no GL error. That says nothing about time.
