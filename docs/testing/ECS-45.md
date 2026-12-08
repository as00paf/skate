# ECS-45 — Ocean in Add Component, and a warning for a second Ocean: how to test

The Ocean component (REN-39) existed but Add Component did not offer it. It is now listed under Rendering. A scene uses
only its first enabled Ocean, so the engine now warns in the Console when a scene has more than one.

1. Open any project and scene. Create an empty object (**GameObject > Create Empty**) and name it `Sea`.
2. In the Inspector, click **Add Component** and type `ocean`. **Expected:** **Ocean** appears under **Rendering** (in
   French: **Océan**). Click it: an Ocean section appears in the Inspector, and the Console shows no warning.
3. Create a second empty object, name it `Sea 2`, and add an Ocean to it the same way. **Expected:** the Console shows
   one warning: *Scene '…' has 2 Oceans, but only the first one (on 'Sea') is used. Remove or disable the Ocean on 'Sea 2'.*
4. Add any other component to any object. **Expected:** the warning is not repeated.
5. Delete `Sea 2`, then add an Ocean to another new object. **Expected:** the warning appears again, naming that object.
6. Save the scene with two Oceans and open it again. **Expected:** the warning appears once when it opens.
7. Undo your edits (or close without saving).

Automated check: `.\gradlew.bat :test --tests "com.pafoid.skate.engine.ecs.systems.SceneCheckSystemTest"`.
