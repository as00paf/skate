# ECS-90 test steps (unused object layer removed)

Nothing visible changes, so there is no demo to add: the object layer had no editor field.

1. Open a project saved before this change: its scenes load with the same objects. Files that still hold a `layer` per object load too; the value is dropped at the next save.
2. In MainScene, press Play: the skater still stands and rides on the ground (collision layers work).
3. Select an object with a Rigid Body: Collision Layer and Collision Mask are still in the inspector.
