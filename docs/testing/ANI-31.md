# ANI-31 test steps (IK inspector presets, target gizmos, IK debug toggle, edit-mode IK preview)

Scene: **Feature Showcase**, Animation area (the characters in the back row). Everything below happens in the editor
without pressing Play, unless a step says otherwise.

- `[Animation] IK presets (select me: pick a preset)`: a walking character with an empty IkSetup.
- `[Animation] IK Setup (select me: IkSetup chains)`: the existing IK character, whose three chains already reach the
  `[Animation] IK target ...` spheres.

## A. Target gizmos

1. Open the Feature Showcase scene and look at the Animation area.
   - Check: each `[Animation] IK target ...` object shows as a small orange wire sphere with a red/green/blue tripod
     (its X, Y and Z axes).
2. Click one of the spheres in the scene view.
   - Check: it gets selected (hierarchy and inspector follow), its sphere turns white, and white lines show the chain
     it drives: hip to knee to foot (or the head for the look target), then foot to the sphere.

## B. Edit-mode IK preview

3. Select `[Animation] IK Setup (select me: IkSetup chains)`. In its **IkSetup** component, tick **IK preview**.
   - Check: the legs bend so the feet reach the two foot targets, and the head turns toward the look target, without Play.
4. Select `[Animation] IK target left foot` and move it with the move gizmo (W).
   - Check: the left leg follows while you drag.
5. Select the character again and untick **IK preview**.
   - Check: it goes back to its unsolved pose. Ctrl+Z does not toggle the preview: it is a view setting and is not saved.

## C. Presets and "Create target here"

6. Select `[Animation] IK presets (select me: pick a preset)`. In **IkSetup**, open **Preset**.
   - Check: the choices are Custom, Humanoid walker and Skater; it reads Custom (no chains yet).
7. Choose **Humanoid walker**.
   - Check: **Chains (3)** lists Left foot, Right foot and Look. **Ctrl+Z** empties the chains again in one step; redo
     (Ctrl+Y) brings them back.
8. Open the **Left foot** chain and click **Create target here**.
   - Check: a `Left foot target` child appears under the character in the hierarchy, at its left foot, and is selected
     with its sphere and tripod. The chain's **Target** field reads `Left foot target`.
9. Tick **IK preview** on the character, then select `Left foot target` and drag it up and forward.
   - Check: the foot follows; the knee bends.
10. Click **Create target here** on **Look**, then move `Look target` sideways.
    - Check: its sphere starts about a metre in front of the head, and the head turns to follow it.
11. Ctrl+Z once.
    - Check: the look target disappears and the Look chain's target goes back to `Look target` (unlinked).
12. Choose **Skater** in Preset.
    - Check: five chains (feet on `front foot` / `back foot`, hands on the `grab` / `rail` goals, look at `landing`).
      Edit any chain field: the preset then reads Custom.

## D. IK debug lines

13. In the viewport toolbar, click the person icon next to the atom (physics debug). Its tooltip says "Toggle IK
    debug lines".
    - Check: the button turns green. With **IK preview** on, the character shows the IK debug lines (chain bones,
      target, a yellow line when a target is out of reach). Drag a foot target far away: the yellow miss line appears.
14. Press Play: the lines also show in Play for every character with IK. Click the button again: they disappear.
15. Switch the editor language to French: the preset names, IK preview, Create target here and the toolbar tooltip
    are translated.

Automated: `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.animation.ik.*" --tests
"com.pafoid.skate.engine.ecs.systems.IkEditPreviewTest" --tests "com.pafoid.skate.editor.commands.objects.CreateIkTargetCommandTest"
--tests "com.pafoid.skate.editor.gizmos.IkTargetGizmoTest" --tests "com.pafoid.skate.editor.imgui.components.IkSetupInspector*"
--tests "com.pafoid.skate.game.samples.*"`.
