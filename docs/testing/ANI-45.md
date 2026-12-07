# ANI-45 test steps (runtime root motion, parkour slice i1)

An Animator can now use **root motion**. With it on, the root bone's movement (the hips, unless another bone is
picked) leaves the pose: the character plays on the spot and the movement goes to gameplay. Traversal moves (vault,
climb: later slices) will use it. With **Move the object** also on, the animation moves and turns the object itself.
Root motion is off by default, so every existing character plays exactly as before.

Bundled FBX clips were already loaded in place (the loader strips the hips translation). Their authored hips movement
is now kept aside, in metres, for root motion.

Scene: **Feature Showcase**, Animation area, back row, right of the IK weight curve character:

- `[Animation] Root motion (walks on the spot)`: the walk with root motion on.
- `[Animation] Root motion moves the object (Play: walks forward)`: the walk with root motion and **Move the object**
  on.

A Feature Showcase project made before this change does not have these two characters: create a new one.

## A. The two showcase characters

1. Open the Feature Showcase project and scene. Press **Play** and look at the two root motion characters.
   - Check: `walks on the spot` walks without moving, like the other walking characters.
   - Check: `walks forward` walks forward at a normal walking pace (about one and a half metres a second). Its feet
     do not slide on the floor, and it does not jump back each time the walk loops.
2. Let it walk for a few seconds, then press **Stop**.
   - Check: it is back at its starting place (the scene is restored when Play stops).

## B. The inspector

1. Select `[Animation] Root motion moves the object (Play: walks forward)`. In the **Animator** component, open
   **Root motion**.
   - Check: **Enabled** and **Move the object** are ticked, **Along the ground** and **Turning** are ticked, **Up and
     down** is not, and **Root bone** shows `Automatic (hips)`.
   - Check: every field has a tooltip. Switch the editor language to French: the section is **Mouvement racine**, and
     the labels and tooltips are in French.
2. Untick **Move the object** and press **Play**.
   - Check: the character now walks on the spot (the movement waits for gameplay, and nothing reads it yet).
3. Stop. Untick **Enabled** and press **Play**.
   - Check: it walks on the spot as before this change. The other fields are greyed out while **Enabled** is off.
4. Stop. Press **Ctrl+Z** twice.
   - Check: **Enabled** and **Move the object** are ticked again (each tick was one undo step).
5. Open the **Root bone** list and pick `Spine`. Press **Play**.
   - Check: the character no longer walks forward: the walk does not move that bone.
   - Back on `Automatic (hips)` it walks forward again.
6. Save the scene, reopen it.
   - Check: the Root motion settings are kept.

## C. Nothing else changes

1. Press **Play** and look at the other animated characters (walks, IK, controller, LOD).
   - Check: they play as before.
2. Open **MainScene** and ride.
   - Check: the skater animates as before (root motion is off on it).

Automated:

- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.animation.RootMotionTest"`: extraction between two
  times, across the loop, yaw and facing frame, pinning in place, the hips by default and the bone override, and the
  state machine's per-update movement.
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.systems.AnimationSystemRootMotionTest"`: off by
  default (pose moves, nothing to gameplay), on (in place, movement to gameplay), with a controller, the override,
  Move the object, saved settings.
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.animation.RootMotionRealAssetsTest"`: the bundled James
  model and `walking.fbx`: walking speed, hips pinned, object walks.
- `AnimatorInspectorTest.AnimatorRootMotion_UndoRedoThroughHandler_StringsTranslated` and
  `FeatureShowcaseSmokeTest.Showcase_Animation_RootMotionCharactersLoadTheirSettings`.
