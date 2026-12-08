# ECS-43 — Foliage in Add Component: how to test

The Foliage component (REN-38) existed but was missing from the engine's component list, so the editor's Add Component
menu never offered it. It is now listed under Rendering.

1. Open any project and scene, and select an object (or create an empty one with **GameObject > Create Empty**).
2. In the Inspector, click **Add Component** and type `foliage` in the search box. **Expected:** **Foliage** appears
   under **Rendering** (in French: **Végétation**).
3. Click it. **Expected:** a Foliage section appears in the Inspector with its area size, layers, placement and seed
   fields. Open **Add Component** again: Foliage is no longer offered for this object.
4. Save the scene, reopen it, and select the object. **Expected:** the Foliage component and its values are still
   there.
5. Undo your edits (or close without saving).

Automated checks: `.\gradlew.bat :test --tests "com.pafoid.skate.engine.ecs.components.FoliageComponentRegistrationTest" --tests "com.pafoid.skate.editor.ui.windows.scene.AddFoliageMenuTest"`.
