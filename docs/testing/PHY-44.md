# PHY-44 — Placed model gets the collider its import settings ask for: manual test

Needs a **new project** made from the **Feature Showcase** template. It writes `Assets/Models/ShowcaseImportedBank.obj`, a copy of the engine bank whose import settings have **Collision = MESH**.

1. Create a new Feature Showcase project and open `FeatureShowcase`. Focus the **Physics** area.
2. Find the flat yellow pad `[Physics] Drop ShowcaseImportedBank here` (front middle of the area, between the two PHY-13 banks) and the yellow ball `[Physics] Ball over imported bank` hanging above it.
3. In the Assets panel, open `Models` and select `ShowcaseImportedBank.obj`. The model import settings show **Collision: MESH**.
4. Drag `ShowcaseImportedBank.obj` from the Assets panel onto the yellow pad. A `ShowcaseImportedBank` object appears. In the Inspector it has a **MeshCollider3D** and a **RigidBody3D** set to **Static**.
5. Press **Play**. The yellow ball lands on the bank and rolls down its slope instead of falling through it. Stop.
6. Select `ShowcaseImportedBank.obj` again, set **Collision** to **CONVEX** and click **Apply**. Delete the bank you placed and drag the model onto the pad again. The new object has a **CustomCollider3D** (convex hull) and a static **RigidBody3D**. On Play the ball rolls down it the same way.
7. Repeat with **BOX**: the new object has a **BoxCollider3D** that fits the bank's bounds. With **NONE**, the new object has no collider and no RigidBody3D, and on Play the ball falls through the bank to the floor.

Undo (Ctrl+Z) after a drop removes the placed object together with its collider.
