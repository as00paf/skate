# ECS-60 (GUI-38b): camera FOV axis, reference aspect, orthographic size

What changed: `CameraComponent` has `FOV Axis` (Vertical / Horizontal / Fit), `Reference Aspect` (16:9 = 1.778) and
`Orthographic Size` (half the visible height in metres at the reference aspect, before zoom). Cameras the editor
creates are **Fit**; cameras in existing scenes load as **Vertical** with the old framing.

## Steps

1. Open the editor, create a new scene (File > New Scene). Select `Camera`: the inspector shows **FOV Axis = Fit**,
   **Reference Aspect = 1.778**, **Orthographic Size = 540**.
2. Right-click in the viewport > Create Camera (or Add Component > Camera on any object): the new camera is also
   **Fit**.
3. Open an existing scene with a camera (e.g. the Feature Showcase): its camera shows **FOV Axis = Vertical**, and
   Play frames the scene exactly as before.
4. Fit on a tall view: select the scene camera, set FOV Axis = Fit, press Play, then make the viewport panel tall and
   narrow (drag the dock splitter until it is taller than wide). The view widens vertically: everything visible on
   the left and right edges at 16:9 stays visible. Set FOV Axis = Vertical: the same tall panel now crops the sides
   (tunnel vision). Horizontal behaves like Fit on a tall panel and crops the top and bottom on a very wide one.
5. Orthographic: tick Orthographic on the camera, Play, then resize the viewport panel (keep its ratio roughly the
   same, e.g. shrink the editor window): the same world area stays visible at any size (before, a bigger panel showed
   more of the world). Change Orthographic Size: smaller zooms in.
6. With the camera selected, its frustum gizmo in the editor viewport matches the framing Play shows for each axis.
