# ANI-47 test steps (motion warping and the Warp row, parkour slice i2)

A clip can now have **warp windows**. While a window plays, the root motion bends so the character's root lands on a
**target** when the window ends (and faces the target's direction). Gameplay sets that target, for example the
vault's hand plant (GPL-55) or a ledge. Without a target, the clip plays as authored. The bend stays within limits
(at most 30 % of the window's own movement and 45 degrees). A window only bends what root motion moves.

The Animation editor has a new **Warp** row, under **Events**, to add, move, resize and edit the windows. With a
window selected, the pose preview draws the root's path: grey as authored, blue when warped onto a ghost target.

A scene object can be a target too: give it a **Warp Target** component with the window's name.

Scene: **Feature Showcase**, Animation area, back row, right of the two root motion characters:

- `[Animation] Motion warp (Play: first step lands on the marker)`: plays `ShowcaseWarp.skanim` (the walk with its
  hips movement baked in and a `land` warp window from 20 % to 80 % of the cycle), with root motion moving the object.
- `[Animation] Warp target (the step lands here)`: an empty object with a **Warp Target** (window `land`, character
  the one above), 0.2 m to the side of where the walk lands on its own and turned 25 degrees.

A Feature Showcase project made before this change does not have them: create a new one.

## A. The showcase character lands on the marker

1. Open the Feature Showcase project and scene. Select the warp target object to see where it is (its gizmo).
2. Press **Play** and watch the motion warp character.
   - Check: during its first walk cycle it drifts smoothly sideways (no jump) and, at about 80 % of the cycle, its
     hips are over the marker, turned 25 degrees like the marker.
   - Check: it then keeps walking in the direction it now faces. The next cycles walk straight on, as authored (the
     marker is used once).
3. Stop. Select the warp target and move it about 0.3 m further along. Press **Play**.
   - Check: the character lands on the new place.
4. Stop. Move the marker 3 m away. Press **Play**.
   - Check: the character only bends part of the way towards it (the limits) and does not slide or jump.
5. Stop and press **Ctrl+Z** until the marker is back. Clear the marker's **Warp window** field and press **Play**.
   - Check: the character walks straight on, as authored.

## B. The Warp row in the Animation editor

1. In the **Project** window open `Assets/Animations/ShowcaseWarp.skanim` (double-click).
   - Check: under **Events** there is a **Warp** row with a band named `land` over frames about 20 % to 80 % of the
     clip. Hovering the row or the band shows a tooltip.
2. Click the band.
   - Check: the side panel shows **Warp window: land** with its name, **Start frame**, **End frame**, **Along the
     ground**, **Up and down**, **Turning**, **Preview target** and **Preview turn**, each with a tooltip.
   - Check: the pose preview draws the hips' path on the floor: grey (authored) and blue (warped), the blue thicker
     inside the window, and a ring with a facing line where the window lands (the ghost target). Hovering the ring
     names the window.
3. Change **Preview target** and **Preview turn**.
   - Check: the ring moves and turns, and the blue path bends to reach it, starting at the window's start and
     carrying on after its end. The grey path does not change. These two fields are not saved and add no undo step.
4. Drag the band along the row, then drag its left and right edges.
   - Check: it moves and resizes snapped to frames, never past the clip's ends, and an edge never crosses the other.
     Each drag is one **Ctrl+Z** step (**Move Warp Window** in the history).
5. Drag along an empty part of the row.
   - Check: a new window (`warp`) is drawn out and selected. **Esc** during the drag drops it.
6. Rename it in the name field (**Rename**), untick **Turning**, set its frames in the fields, then press **Delete**.
   - Check: each is one undo step with its own name in the history (Rename / Set Warp Window Axes / Set Warp Window
     Frames / Delete Warp Window), and **Ctrl+Z** brings the window back.
7. Save the clip, close it and open it again.
   - Check: the windows and their settings are kept.
8. Open a clip that does not move its root (any clip with no hips movement) and add a warp window.
   - Check: the panel says the clip does not move its root, so a warp has nothing to bend.
9. Switch the editor language to French.
   - Check: the row is **Déformation**, the panel, tooltips and history names are in French, and the component is
     **Cible de déformation**.

## C. Nothing else changes

1. Press **Play** and look at the other animated characters, including the two root motion characters.
   - Check: they play as before.
2. Open **MainScene** and ride.
   - Check: the skater animates as before.

Automated:

- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.animation.MotionWarpTest"`: the window end reaches the
  target, no target plays unwarped, chained windows, yaw, limits, runtime steps.
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.animation.edit.WarpWindowsTest"`: `.skanim` round
  trip and validation, edits, retime / trim / cut.
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.systems.AnimationSystemWarpTest"`: in the
  Animation system: no target, a target with yaw, limits, a controller, a scene Warp Target used once, another
  character's target ignored.
- `RootMotionRealAssetsTest.BakedSkanimCopy_MovesItsHipsLikeTheWalk_AndWarpsOntoATarget` (James and
  `walking.fbx`), `AnimationEditorWarpTest`, `AnimationEditorWindowRenderTest.WarpRow_RendersWithASelectedWindowAndThePath_WithTranslatedStrings`,
  `FeatureShowcaseSmokeTest.Showcase_Animation_WarpCharacterAndMarker`.
