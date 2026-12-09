# PHY-61: wheel visuals and the script vehicle's hand brake and wheels

For TLG-13b's race car (docs/design/TLG-13.md, Q4):
- **Vehicle Wheel** component (Physics category): put it on a child object of a vehicle and pick the wheel number. In
  Play, the object follows that wheel each frame: it sits at the wheel's mount, moves up and down with the
  suspension, turns with the steering and spins as the wheel rolls. It works on Bullet, Jolt and Simple. Options:
  Follow Steering, Follow Suspension, Spin (all on), and Rest Rotation, which turns a mesh modelled along another axis
  so its axle lies on X. For example, the engine's cylinder stands on Y, so it needs 0, 0, 90. The editor does not
  move the object.
- **Scripts:** `ScriptVehicle.handBrake` (0 to 1) is new. `ScriptVehicle.wheels` lists each wheel's state after the
  last physics step: grounded, compression, steerAngle, angularVelocity, rotationAngle, load, longitudinalSlip and
  lateralSlip. These work in Kotlin, TypeScript and Lua (in Lua, `car.wheels[1]` is wheel 0), and show in code
  completion.

Keep the vehicle object evenly scaled: the wheels land in the right place under any scale, but a spinning wheel under
an unevenly scaled parent is drawn skewed. Put the chassis mesh on its own child instead. This is why the showcase's
toy car (one stretched box) has no wheel visuals; TLG-13b's car will.

## Steps

1. Create an empty object "Car" at height 1.5 m and add a RigidBody3D (Dynamic, mass 1000), a Box Collider (half
   extents 1, 0.3, 1.8) and a Vehicle component. Add a child cube for the body (scale 1, 0.3, 1.8). Add a floor
   underneath.
2. Add four child objects with a cylinder mesh, scale 0.7, 0.2, 0.7, each with a **Vehicle Wheel** component: wheel
   0, 1, 2 and 3, and Rest Rotation 0, 0, 90. Hover the rows: EN and FR tooltips.
3. Press Play. Expected: each cylinder jumps to its wheel's corner and hangs at full suspension while the car falls.
   When the car lands, the wheels move up by a few centimetres.
4. Drive with a script (or the showcase's `ShowcaseVehicle.kts` keys, attached to the car). Expected: the front
   wheels turn left and right with the steering, and every wheel spins forward as the car drives forward and
   backward in reverse.
5. Untick Spin on one wheel: it slides without turning. Untick Follow Suspension on another: it stays low when the
   car rests.
6. Script: in a `.kts` on the car, set `vehicle.handBrake = 1f` while a key is held. Log
   `vehicle.wheels[2].lateralSlip`. Expected: the rear wheels lock and the slip value rises in a turn.
7. Repeat step 4 with Project Settings › Physics backend set to Jolt, then Simple.

## Covered headlessly

- `VehicleWheelVisualsTest`:
  - `Pose_SitsAtTheMount_DownTheSuspensionLessItsCompression`: the mount, full extension, compression, the toggle,
    and a scaled parent;
  - `Pose_SteersRightTowardMinusX_AndARollForwardSpinsTheTopForward`;
  - `Pose_AppliesTheRestRotationBeforeSteeringAndSpin`;
  - `WheelObjects_CompressSteerAndSpinWithTheSimulation` on Bullet, Jolt and Simple: the wheel objects are untouched
    before the first step, droop in the air, sit up their springs at rest, the front pair steers right with the
    steering, and the rear wheel spins forward in step with its state while the car drives.
- `ScriptVehiclePhysicsTest`:
  - `VehicleFacade_ClampsInputsAndReportsWheels`: handBrake is clamped; wheels has one entry per wheel, zero before
    the first step, then a copy of each state;
  - `LuaScript_DrivesTheVehicleAndRunsAnOverlapQuery`: a Lua script reads `wheels` and sets `handBrake` from them.
