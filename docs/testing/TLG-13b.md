# TLG-57 (TLG-13b): Racing template, a car time trial

Setup: in the editor, choose **New Project**, pick the **Racing** template and give it any name. The project opens on
the `Racing` scene.

The wheels steer, spin and follow the suspension, and Space is the hand brake (TLG-58, steps in
docs/testing/TLG-58.md).

## In the editor

1. Look at the viewport and the Hierarchy.
   - Expected: a dark asphalt ground and a raised green infield. A rectangular asphalt track 12 m wide runs
     round it, with dirt, grass and gravel run-off outside it, then white walls with a red block in each corner.
   - Expected: four gates (two white posts with a banner across the track). `Gate_0` has a white banner and a wide
     white line on the ground; the other three banners are yellow.
   - Expected: a red car sits on the right straight, just before `Gate_0`, facing it.
   - Expected: the Hierarchy lists `Ground`, `Infield`, `Wall_*`, `Corner_0..3`, `Gate_0..3`, `Car` (children `Body`,
     `Cabin`, `Wheel_0..3`), `Camera`, `Hud` and `RaceController`.
2. Select `Car`.
   - Expected: it has a **Rigid Body 3D** (mass 1500), a **Box Collider 3D** and a **Vehicle** component with four
     wheels.
3. Open **Key Bindings**.
   - Expected: a *Racing* category with **Drive**, **Steer** and **Restart**.

## In Play

4. Press **Play**. The first Play compiles `race.kts`; wait for it.
   - Expected: the camera is behind the car.
   - Expected, top left: *Lap 0 / 3*, *Time 0:00.0*, *Last lap -*, *Best lap -*. Top right: *0 km/h*.
   - Expected, under the HUD: *Drive through the start line to start the clock*. The controls are at the bottom.
   - Expected: the `Gate_0` banner is yellow and the others are white.
5. Hold **W**.
   - Expected: the car pulls away and the speed rises. As it crosses the start line, the clock starts, *Lap 1 / 3*
     shows, and the hint becomes *Next: the yellow gate*. The `Gate_1` banner (far end) turns yellow and `Gate_0`
     turns white.
6. Steer with **A / D** round the circuit (every corner is a right turn) and drive through each
   yellow gate.
   - Expected: each gate turns white as you pass it, and the next one turns yellow.
7. Drive through the start line again.
   - Expected: *Lap 2 / 3*. *Last lap* and *Best lap* show the first lap's time.
8. While moving, hold **S**.
   - Expected: the car brakes to a stop, then reverses.
9. Turn round and drive backwards through a gate (the wrong way), or skip a gate.
   - Expected: the gate does not count. The lap does not end at the start line until every gate has been passed in
     order.
10. Drive fast into a corner block or wall until the car rolls. If it won't roll, any time it lies on its side or
    roof works.
    - Expected: about 1.5 s after it lands on its side or roof, the car is put back upright on the last gate passed,
      facing along it. The race goes on.
11. Finish the third lap.
    - Expected: *Finished in m:ss.s! Best lap m:ss.s. R to race again*. The clock stops, the car brakes to a stop and
      the throttle does nothing.
12. Press **R**.
    - Expected: the car is back at the start, *Lap 0 / 3*, *Time 0:00.0*, and *Best lap* keeps its time.
13. With a gamepad: right trigger accelerates, left trigger brakes and reverses, the left stick steers, **B** is the
    hand brake, and **Y** restarts.
14. Stop Play.
15. In **Project Settings**, set the physics backend to **Jolt**, press **Play** and drive one lap.
    - Expected: the car drives alike, and the gates and laps work as before.

## In an export

16. **File > Export Project** (defaults). Run the exported game and repeat steps 4 to 7, 11 and 12.
    - Expected: the same as in Play.

Automated:

- `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.RacingTemplateTest"`:
  - the gates lie on the 280 m centre line and point round the loop;
  - the car, its wheel objects and the chase camera are set up;
  - every circuit box is static and solid;
  - the input actions;
  - with an autopilot, the car drives a whole lap through the gates in order on Bullet and on Jolt, staying off the
    walls and the infield.
- `tools/herdr/build.sh test --module tools:cli --tests "com.pafoid.skate.cli.RacingSampleTest"`:
  - `skate sample racing` validates and runs headless with its script, strings and actions;
  - the script's drive mapping, gate order, laps, times, best lap, finish, reset, and flip and fall recovery.
- `SampleExportTest` exports it.
