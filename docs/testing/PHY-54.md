# PHY-54: runtime break path (PHY-29 slice 29o)

## Not testable in the editor until ECS-41

`DestructionSystem` is registered (ECS-40) but `DebrisSystem` is not yet (ECS-41). Without it a SHATTER prop breaks like
REMOVE, so nothing is cut at runtime in Play. Once ECS-41 has landed:

1. Open a scene with a floor. Add a crate made of a **closed** model (every edge shared by two faces, at most 4096
   triangles; a Blender cube or a primitive box exported as `.glb` works) with a `RigidBody3D` (mass 20), a box
   collider and a **Destructible** component: mode Shatter, **Fracture Asset empty**, Fracture Source Auto, Integrity 50,
   Impact Threshold 0.
2. Press Play and drop another body onto it, or select it and click **Break Now** in its inspector. Expected: for a
   frame or two the crate stays as it was, then it falls apart into 4 to 12 pieces (more with a harder hit) whose cut
   faces use the crate's first material. A crate resting on the floor keeps a base piece standing where it was, on the
   side away from the hit. A crate thrown through the air breaks entirely.
3. Hit a large piece hard: it breaks again into 2 to 6 smaller pieces. Their pieces don't break a third time; they
   disappear instead.
4. Set the crate's Rigid Body to Static and break it: the base stays static. Save the game state and load it (when
   REN-37 saves exist; until then this is covered by a headless test): the base is back, identical, and the loose
   pieces are gone.
5. Use a model that isn't closed (a plane, or a mesh with holes): breaking it removes it, with one warning in the
   console naming it.

## Covered headlessly

- `RuntimeBreakTest` (Bullet, Jolt and Simple): a flying crate breaks entirely into runtime pieces with uploaded looks
  and depth-1 destructibles; the crate stays solid until its job finishes; 6 steps without a result remove it; an open
  or unreadable model is removed with a warning; a static crate on the floor keeps a base on the floor side away from
  the hit and stays as a marker; the base rebuilt from the saved seed and point is identical; a post under a parent
  keeps the parent side; pieces break again until depth 2, then turn to dust; the family budget turns later breaks to
  dust.
- `RuntimeFractureServiceTest`: at most 2 jobs at once, first breaks before re-fractures, the cache returns the same
  result for the same key without a job, failures are reported.
- `RuntimeBreakMathTest`: piece counts, the 5 cm impact cell, seeds that carry the piece count, re-fracture seeds, the
  anchor site, the split by material slot.
