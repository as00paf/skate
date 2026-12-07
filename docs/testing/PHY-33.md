# PHY-33: Generate colliders from the mesh (manual test)

Any project made from the **Feature Showcase** template works. Open `FeatureShowcase` and use the legend to fly to the **Physics** area. Stay in edit mode.

## Custom Collider (one hull)

1. In the Hierarchy, select **`[Physics] Ball`** (a sphere). In the Inspector, click **Add Component › Custom Collider**. The new component shows **Hull points: 8 points** (its default small box) and a **Generate from mesh** button. Hover the button: the tooltip explains it.
2. Click **Generate from mesh**. **Hull points** now reads about **128 points** (the sphere has 382 vertices; the hull keeps the most outer ones, 128 at most). With the collider wireframes shown, the green hull now hugs the sphere.
3. Press **Ctrl+Z**: back to **8 points**. **Ctrl+Y**: about 128 again.
4. Set the Custom Collider's **Offset** to (0, 1, 0), then click **Generate from mesh** again: the offset goes back to (0, 0, 0). One Ctrl+Z restores the offset and the previous hull together.
5. Remove the Custom Collider again (or press Ctrl+Z until it is gone).

## Compound Hull and Mesh colliders

1. On the same ball, add a **Compound Hull Collider** and click **Generate from mesh**: it reads **1 hulls** (the sphere has one part) with about 128 points. Ctrl+Z puts the default hull back.
2. Add a **Mesh Collider** and click **Generate from mesh**: **Stored vertices** shows the sphere's vertices and triangles, and **Collision model** is empty. Ctrl+Z puts the default 1 m quad back (4 vertices, 2 triangles). Remove both components afterwards.

## No model

1. Select an object without a mesh, **`[UI] SeedController`** (it only holds a script), and add a **Custom Collider**: **Generate from mesh** is greyed out, and a grey line under it says to add a model (Mesh Renderer) first. Remove the component.

## Translated

1. Switch the editor to French (**Settings › Editor Settings… › Language › Français**): the button reads **Générer depuis le maillage**, and its tooltip and the hint are in French. Switch back to English.
