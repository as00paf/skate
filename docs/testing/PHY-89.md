# PHY-89: inactive objects leave the physics simulation

An object that is disabled, or whose parent is disabled, no longer moves, collides or answers raycasts. It comes back
at its Transform, at rest, when it is active again.

1. Open the editor on any project and make a new scene. Add a static box as a floor: Transform scale (10, 1, 10),
   `RigidBody3D` with body type Static, `BoxCollider3D`.
2. Add an empty object `Group`, and under it a box `Crate` at (0, 4, 0) with a Dynamic `RigidBody3D` and a
   `BoxCollider3D`.
3. Press Play. The crate falls and rests on the floor.
4. Select the floor and clear its enabled checkbox in the Properties window. The floor disappears and the crate falls,
   also when it had been resting for a while.
5. While the crate falls, disable `Group`. The crate disappears. Wait a few seconds and note its Transform: it does not
   change.
6. Enable the floor, then enable `Group`. The crate reappears where it was when you disabled `Group` and falls from
   rest. (If it was already below the floor, it keeps falling.)
7. Stop. The scene is back to its state before Play.
