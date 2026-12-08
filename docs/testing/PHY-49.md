# PHY-49: Bodies on child objects (manual test)

Use a project made from the **Feature Showcase** template (a new one, so the template generates the city). Open `FeatureShowcase`. Stay in edit mode until a step says Play.

## The City area is solid

1. Use the legend to fly to the **City** area. In the Hierarchy, expand **`[City] OSM City`**. It holds `Chunk_…` objects, and each chunk has a static **RigidBody3D** with a collider (a Mesh Collider, or boxes under a **Colliders** child on the Simple backend).
2. Turn on physics debug drawing (the viewport's physics debug toggle). The collider wireframes are drawn over the city's buildings, at the city's small scale on its plinth, not at full size somewhere else.
3. Create an empty object at the top level of the scene (not under the city). Add a **Transform**, a **RigidBody3D** (Mass 1, Dynamic) and a **BoxCollider3D** with Half Extents 0.02 and Margin 0.004. Place it about 10 cm above a tall building (move it with the gizmo until it sits just over a roof).
4. Press **Play**. The box drops onto the roof and stays there. Before this change it fell through the city down to the plinth. Stop.
5. Move the box above a street between buildings and press **Play**. It lands on the street and stops on top of the plinth. Stop.

## A static collider on a child object

1. Create an empty object **Parent** at the top level. Set its Position to (10, 0, 0), Rotation Y to 90, and Scale to (2, 2, 2).
2. Create a child of **Parent** named **Slab**. Add a **RigidBody3D** with Body Type **Static**, and a **BoxCollider3D** with Half Extents (1, 0.25, 1). With debug drawing on, its wireframe is a 4 m × 1 m × 4 m slab centred at (10, 0, 0) in the world.
3. Create a top-level dynamic box (RigidBody3D Mass 1, BoxCollider3D Half Extents 0.1) at (10.5, 3, 0.5). Press **Play**: it lands on the slab, about 1 m above the ground. Stop.
4. Still in edit mode, move **Parent** to (-10, 0, 0). The slab's debug wireframe moves with it. Move the dynamic box to (-10, 3, 0) and press **Play**: it lands on the slab again. Stop.

## A dynamic child object

1. Make **Slab**'s body **Dynamic** (Mass 1), and set **Parent**'s Position to (0, 5, 0) with Rotation 0.
2. Press **Play**. The slab falls in world space while **Parent** stays where it is. Its Position in the Inspector changes relative to **Parent**: it goes negative in Y as the slab falls below it. Stop: the slab returns to where it was before Play.

The rule, documented on `PhysicsSystem`: static and kinematic children follow their parents' edits. A dynamic child simulates in world space and does not follow its parent while simulated, and its Transform is written back relative to the parent. Ragdolls and vehicles stay top-level only.
