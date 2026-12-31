# AND-46: trails on meshes on a phone

Slice 158h of docs/design/REN-158.md. The question: are the mobile settings (1024 window, 3 reads a pixel) right, or
should the phone use other ones?

**Confirmed: the mobile settings stay.** Trails on a mesh that fills the screen cost a Pixel 8 Pro at most 0.6 ms of GPU
time, half of what REN-158 estimated.

## Measured

Pixel 8 Pro, 2244 × 1008, GL ES 3.2, not debuggable, 2026-12-30, job `20261230-195632-android-f395`: wireless adb, not
charging, thermal 0, headroom 0.63 to 0.78, 24 of 24 pairs valid. Two values are the two rounds.

| Compared | Geometry pass, GPU timer | One pass between `glFinish` | Geometry pass, CPU |
|---|---|---|---|
| Trails on (3 reads) against off | +0.08, +0.08 ms on 6.0 | +0.58, +0.51, +0.60, +0.60 ms on 4.2 to 4.5 | +0.02, +0.01 ms |
| 5 reads and the 2048 window against the mobile settings | +0.10, +0.08 ms | +0.09, +0.09, +0.11, +0.07 ms | +0.01 ms |
| Riding at 25 m/s, trails on against off | +0.31, +0.28 ms on 5.8 | not measured | +0.26, +0.27 ms |

- The two methods disagree on what trails cost. The timer gives 0.1 ms, the pass alone 0.5 to 0.6 ms in four of four runs.
  Take the higher one. They agree on the reads: about 0.1 ms for two more.
- Riding costs 0.3 ms of CPU for the uploads. `TrailStampSystem` comes on top and was not measured.
- The frame time moved by 0 to 0.3 ms with the still camera and by 0.3 to 0.6 ms riding, on 12 ms.

![Off, mobile settings, five reads: the screen and its middle at full size](AND-46/phone.jpg)

From top to bottom: off, mobile settings, 5 reads. On the right, the middle of the screen at full size.

The grooves read well with 3 reads: one wall lit, one in shade. With 5 reads they are a little softer, with less contrast,
and lie a fraction of a texel further to one side. In play nobody would tell. 5 reads would fit the time budget too, but
as the engine works today they bring the 2048 window: 4 MiB instead of 1 on the GPU, and the same again on the CPU.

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

## Rehearsed without the phone

On the emulator first (`20261230-191446-android-d72b`, `20261230-193920-android-a718`). It showed that the shots came at
night and under the showcase's menus; the test now holds the clock at 9:00 and hides the menus.
