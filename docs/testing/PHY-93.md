# PHY-93: tyres follow the surface of a mesh

`VehicleComponent` has a new **Surface Grip** check box, off by default. On, the tyres use the grip and rolling
resistance of the ground material's Surface. The Racing template leaves it off until its car is retuned (SMP-63).

1. Create a project from the **Racing** template and open the scene `Racing`.
2. Select `Car`. In Properties, under **Vehicle**, click the **Car** preset: the car then stays on its wheels in corners.
3. Press Play. Hold W along the start straight, steer left onto the brown dirt strip beside it, straighten up and
   release W. The car keeps rolling at almost the same speed, as on the asphalt. Stop.
4. Select `Car` and tick **Surface Grip** under **Vehicle**.
5. Press Play and do step 3 again. On the dirt the car now slows down clearly within 2 to 3 seconds after you release W.
6. Drive back to the asphalt: it grips almost as before. Turn hard on the green grass, then at the same speed on the
   asphalt: on grass the car slides much wider. Stop.
7. Click the **Car** preset again: **Surface Grip** stays ticked.
8. Optional: repeat steps 3 to 6 with the project's physics backend set to Jolt. The car behaves the same.
9. Optional: open another scene with a vehicle (Feature Showcase) and drive it. It behaves as before.
