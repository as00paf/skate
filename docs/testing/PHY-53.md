# PHY-53: editor fracture generator (PHY-29 slice 29h)

## In the editor

1. Open a project. In the Asset Browser's Models tab, pick a **closed** model of at most 4096 triangles (a box or a
   crate exported from Blender as `.glb` or `.obj` works). Right-click it: the menu has **Generate Fracture…** below
   Create Fracture Data. Hover it: its tooltip explains it.
2. Click it. A dialog titled Generate Fracture opens with the model's file name, Pieces (12), Seed (1) with a re-roll
   button, Interior Material (Same as the surface, then the model's materials), Keep a Base, and Preview. Hover each
   field for its tooltip.
3. Click **Preview**. Expected: a line such as "11 pieces (0 anchored). Smallest 3.2 % of the volume, largest
   18.0 %. 0 tiny cells become dust." Nothing is saved: the Asset Browser shows no new file. Change Pieces to 4 and
   click Preview again: fewer, bigger pieces. Click the re-roll button and Preview: the numbers change.
4. Tick **Keep a Base**, pick an Interior Material, and click **Generate**. Expected: the dialog closes, the console
   says "Saved <model>_fractured.obj and <model>_fractured.skfracture: N pieces (1 anchored).", and both files appear
   beside the model.
5. Select the new `.skfracture`. Its inspector lists the pieces `<model>_piece_0`… with one anchored, and draws
   their hull wireframes.
6. Add a prop with that model, a static `RigidBody3D`, a box collider and a Destructible: mode Shatter, Fracture
   Asset the new `.skfracture`. Hold **Preview Break** in its inspector: the pieces fly apart in the viewport, the
   base piece staying in place (grey).
7. Ctrl+Z: both generated files go away together. Ctrl+Y brings them back.
8. Try a model that isn't closed (a plane): Generate stays enabled, but Preview says the model is not closed, and
   Generate writes nothing and logs the same message.

Breaking the prop in Play spawns the pieces only once `DebrisSystem` is registered (ECS-41).

## Covered headlessly

- `FractureGeneratorTest`:
  - each piece is named and written as one OBJ object, with the materials' `usemtl` groups;
  - the pieces fill the model's volume and are not anchored by default;
  - the same seed gives the same file and another seed another cut;
  - the interior material and a base on the bottom;
  - smaller pieces near the impact point;
  - an open mesh is refused.
- `FractureActionHandlerTest`:
  - Generate writes the OBJ and the `.skfracture` naming it by GUID, in one undo step;
  - the engine's model loader reads the OBJ, and every piece finds the parts that draw it where its centre says;
  - `FractureAssets` loads the `.skfracture` from the registry;
  - an open or unreadable model writes nothing;
  - the dialog's choices stay in range, and the preview text is translated.
