# PHY-96: the Car preset works with traction control and anti-lock brakes

The **Car** preset now has tyres that grip from zero slip, so **Vehicle Assists** can hold their slip. It is also heavier
(1500 kg instead of 1000), has heavier wheels, and brakes harder in front than at the back. A vehicle that already has
the preset keeps its old values until you click **Car** again.

1. Create a project from the **Racing** template and open the scene `Racing`. Select `Car`. In Properties, under
   **Vehicle**, click the preset **Car**. Check: the Rigid Body's mass is 1500, and in the first wheel the first point of
   **Longitudinal Friction** has a grip of 1.1.
2. `Car` already has **Vehicle Assists**. Press **Play** and hold W from a standstill. Check: the rear wheels spin only
   for a moment, then the car pulls away cleanly.
3. At about 80 km/h hold S. Check: the wheels keep turning until the car almost stands. Press **Stop**.
4. Remove the component **Vehicle Assists** and repeat steps 2 and 3. Check: the rear wheels spin for longer, and
   under full braking wheels stop turning before the car does. Press **Stop**.
5. Undo (Ctrl+Z) twice. Check: **Vehicle Assists** and the old curve (first grip 1.32) are back; the car drives as
   before.

## Automated

- `VehicleAssistsTest`: the preset on its own mass and centre of mass, Bullet and Jolt: over 20% slip in under 10% of the
  launch to 100 km/h, no slower launch than without the assists, and no locked wheel under full braking.
