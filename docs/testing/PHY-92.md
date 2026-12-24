# PHY-92: centre of mass, air drag and downforce

`RigidBody3D` has a **Center of Mass** (metres from the body's origin; 0, 0, 0 changes nothing). `VehicleComponent` has
**Air Drag** and **Downforce** (0 is none). The Car, Kart and Sled presets set all three. The Racing template's
car uses them too (SMP-63), so the steps below first set them back to 0.

1. Create a project from the **Racing** template and open the scene `Racing`. Select `Car`: remove **Vehicle Assists**,
   set **Center of Mass** to `0, 0, 0`, and **Air Drag** and **Downforce** to `0`.
2. Press Play. Hold W to about 60 km/h, then hold A or D. The car rolls onto its roof within about 1.5 s and is put
   back on the start line. Stop.
3. Select `Car`. In Properties, under **Rigid Body**, set **Center of Mass** Y to `-0.5`.
4. Press Play and do the same. The car turns and its tyres slide, but it stays on its wheels at any speed. The box of the
   car sits at the same height and in the same place as before: only its balance moved. Stop.
5. Under **Vehicle**, set **Air Drag** to `5`. Press Play and hold W on the straight: the car stops gaining speed much
   earlier than before. Stop, and set it back to `0`.
6. Still under **Vehicle**, click the **Car** preset. **Center of Mass** Y becomes `-0.55`, **Air Drag** `0.45` and
   **Downforce** `0.6`, in one step: Ctrl+Z restores all of them, the mass and the wheels.
7. Set **Center of Mass** back to `0, 0, 0`, press Play and corner again: the car rolls over as in step 2.
8. Optional: repeat steps 2 to 4 with the project's physics backend set to Jolt.
