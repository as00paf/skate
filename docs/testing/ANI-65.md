# ANI-65: cached IK target lookup

IkSetupSystem no longer searches the scene by name every frame for a chain's target. It keeps the object it found and
checks each frame that the object still has that name and still sits in the same place: under the character, or in the
scene outside other characters. It searches again only when the scene structure changes or the cached target is renamed
or moved out. If a name finds nothing, it tries again every 30 frames (0.5 s at 60 fps).

## Automated

`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.systems.IkSetupSystemTest"`. It covers: no search
while the cache holds, the target's transform is followed, rename and removal fall through to the next match, a target
moved into another character, a missing name found after a rename, and a new child in the character winning after a
structure change.

## Manual (editor)

1. Open a scene with a character that has an IkSetup whose chain target is a scene object (for example `Grip`), and
   turn on the setup's Preview.
2. Move `Grip`: the limb follows.
3. Rename `Grip` to something else: the limb lets go at once. Rename it back: the limb reaches it again within about
   half a second.
4. Delete `Grip`: the limb lets go. Undo: it reaches again.

Behaviour change: if a second object is renamed to a name that already has a target, the old target stays until the
scene structure changes (add, remove or reparent anything).
