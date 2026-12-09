# TLG-58: Racing car wheels (PHY-61 wheel visuals) and hand brake

Setup: in the editor, choose **New Project**, pick the **Racing** template and give it any name. The full race steps are
in docs/testing/TLG-13b.md.

## In the editor

1. Expand `Car` in the Hierarchy and select `Wheel_0`.
   - Expected: it has a **Vehicle Wheel** component with Wheel **0**, Follow Steering, Follow Suspension and Spin
     ticked, and Rest Rotation (0, 0, 90).
   - Expected: `Wheel_1`, `Wheel_2` and `Wheel_3` have Wheel 1, 2 and 3.
2. Look at the car in the viewport.
   - Expected: four black wheels lie on their sides under the corners of the red body. They do not move in the editor.

## In Play

3. Press **Play** and hold **W**.
   - Expected: the car settles on its wheels (they sit on the ground, not in it or above it) and pulls away. The wheels
     visibly roll forward, faster as the car speeds up.
4. While driving, hold **A**, then **D**.
   - Expected: the two front wheels turn left, then right. The rear wheels stay straight.
5. Drive over the start line's edge and through a corner at speed.
   - Expected: the wheels move up and down a little with the suspension. On the outside of the corner they sink more.
6. At speed, steer into a corner and hold **Space** (gamepad **B**).
   - Expected: the rear wheels stop turning and the car's back end slides out (a hand-brake drift). Let go of Space and
     the rear wheels roll again.
7. Hold **S** until the car reverses.
   - Expected: the wheels roll backwards.
8. Stop Play.
   - Expected: the wheels go back to their editor pose under the car.

## In an export

9. **File > Export Project** (defaults). Run the exported game and repeat steps 3, 4 and 6.
   - Expected: the same as in Play.

Automated:

- `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.RacingTemplateTest"`:
  - each wheel object has its wheel component, and the car's root is unscaled;
  - while an autopilot drives a whole lap on Bullet and on Jolt, every wheel spins, the front pair steers into the
    corners, the rear pair stays straight, and every wheel hangs on its suspension.
- `tools/herdr/build.sh test --module tools:cli --tests "com.pafoid.skate.cli.RacingSampleTest"`: the hand brake action
  sets the car's hand brake.
