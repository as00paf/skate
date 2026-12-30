# SMP-64: Racing's new circuit and look

The **Racing** template has a 1.1 km circuit with a town in the middle, a real car model (Quaternius, CC0), and R held
down now returns the car to the last gate.

![The circuit from above](SMP-64/circuit.jpg)

## Steps

1. **File > New Project > Racing** (an older project keeps its old circuit), then press **Play**. The first Play compiles
   the script; wait until the car can move.
   - Expected: an orange car stands before a chequered line under a gate, with buildings on both sides.

   ![Start line](SMP-64/start-line.jpg)
2. Hold **W**. Expected: the engine is heard, revs up and drops at each gear change. The view widens with speed. The
   clock starts at the line.
3. Drive on through the hairpin. Expected: the car turns in without rolling over, and its front wheels turn with the steering.

   ![Hairpin](SMP-64/hairpin.jpg)
4. Follow the yellow gates: a left and a right corner, a chicane, then a small jump. Expected: the car leaves the ground
   for a moment and lands on its wheels.
5. Take the long right bend and stay on the throttle down the start straight. Expected: about 150 km/h before you brake for
   the hairpin. A clean lap takes 45 to 60 s.

   ![Chase view](SMP-64/chase-view.jpg)
6. Hold **D** and tap **Space** at 60 to 90 km/h. Expected: the car drifts, the tyres leave dark marks and smoke, and
   you hear them skid.

   ![Tyre marks](SMP-64/tyre-marks.jpg)
7. Drive onto the gravel outside a corner, then onto the brown and coloured strips beside the start straight. Expected:
   the car slows down, and the sound and the dust change with the ground.
8. Drive into a barrier at speed. Expected: the car stops or bounces off; it does not go through.
9. Hold **R** for a second. Expected: the car stands on the last gate you passed and the clock runs on.
10. Tap **R**. Expected: the race starts again from the start line, *Lap 0 / 3*.
11. With a gamepad: right and left trigger, left stick, **B** for the hand brake, **Y** tapped and held as R above.
12. **File > Export Project**, run the game and drive a lap. Expected: the same as in Play.

Look for: a wheel that is not in its arch or sinks into the road, a gap or a step in the road, flicker of the painted
lines in the distance.

## Checked by the agent

- An autopilot drove three laps headless on Bullet and on Jolt: about 51.8 s from a standing start, then 49.5 s, up to
  152 km/h, without a respawn or a wheel off the asphalt.
- The exported game, with a copy of the script that steers by itself, drove two laps on each backend: 51.8 and 49.6 s, no
  respawn and no error.
- Frame time of that exported game over 120 s, 1920 x 1080, OpenGL, vsync off, Intel Arc Pro B390 (integrated), the first
  tenth of the frames left out:

| Backend | Median | 99th percentile | Frames over 16.7 ms |
|---|---|---|---|
| Bullet | 2.1 ms | 2.6 ms | 1 of 49779 |
| Jolt | 2.5 ms | 4.4 ms | 2 of 42749 |

- The exported runs and the frame times are from just before one last change: the barrier outside the corner after the
  hairpin moved 2.5 m inwards. The headless laps and the pictures were done again after it.
- Steps 6, 9 and 10 with scripted keys. Not run: a gamepad. The sounds were not listened to.
