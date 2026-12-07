# ANI-32 test steps (IK weight curves in `.skanim` clips)

A `.skanim` clip can now hold an **IK weight curve** per IkSetup chain: 0 lets the animation play, 1 hands the limb to
IK. While the clip plays, the curve multiplies the chain's IkSetup weight and the controller state's IK weight. The
Animation editor has a new **IK Weights** tab to add, key and edit these curves.

Scene: **Feature Showcase**, Animation area, back row, right end:

- `[Animation] IK weight curve (Play: left foot reaches mid-step)`: walks the clip `Assets/Animations/ShowcaseIkWeights.skanim`
  (the walk plus a smooth "Left foot" curve: 0, up to 1 between 30 % and 45 % of the cycle, back to 0 at 70 %).
- `[Animation] IK curve target left foot`: the sphere its left foot reaches for.

## A. The curve drives the IK in Play

1. Open the Feature Showcase project and scene. (A project made before this change has no `ShowcaseIkWeights.skanim`: create
   a new Feature Showcase project.)
2. Press **Play** and look at the IK weight curve character.
   - Check: it walks normally for most of the cycle; once per cycle its left foot lifts to the target sphere, holds
     there briefly, and goes back to walking. The change eases in and out, with no snap.
3. Compare with `[Animation] IK Setup (select me: IkSetup chains)`, whose feet stay on their targets all the time.

## B. The Animation editor shows and edits the curve

4. Stop Play. In the **Project** window open `Assets/Animations/ShowcaseIkWeights.skanim` (double-click), or open it
   from the Animation editor's clip list.
5. Click the **IK Weights** tab (next to Dope Sheet and Curves).
   - Check: **Chain** reads `Left foot`, **Smooth** is ticked, and the graph shows an orange curve from 0 (bottom) up to
     1 (top) and back, with five white diamond keys. The text "Weight at playhead" follows the playhead as you scrub
     the ruler or press Play in the editor.
6. Click the key at the top of the rise.
   - Check: it turns yellow and the **Frame** and **Weight** fields show it. Drag the **Weight** slider to 0.5 and release.
     **Edit > Undo** puts it back to 1 in one step.
7. Drag a key in the graph left/right and up/down, then release.
   - Check: it moves in time (snapped to frames when Snap is on) and in weight (0 to 1); one undo step per drag. Esc
     during a drag cancels it.
8. Double-click an empty spot of the graph.
   - Check: a key appears there (time and weight under the mouse) and the playhead moves to it.
9. Untick **Smooth**: the curve becomes straight lines between keys. Undo restores it.
10. Click **+**. The popup lists the preset chain names not used yet (Right foot, Look, Left hand, ...). Pick **Look**.
    - Check: the Chain combo now shows Look, with one key of weight 1 at the playhead. Use the trash button next to the
      chain to remove it again (undoable). The pen button renames a curve.
11. Save the clip (disk button), close and reopen it.
    - Check: the curves and their keys are still there. Press Play in the scene: the character uses the edited curve.
12. Switch the editor language to French: the tab ("Poids IK"), its buttons, fields and tooltips are translated, and
    the undo history names the edits ("Clé de poids IK", "Déplacer une clé IK", ...).

## Notes

- A curve's chain name must match a chain name in the character's IkSetup ("Left foot", not "left foot").
- **Retime** and **Trim** stretch or cut the IK curves with the clip. **Mirror** does not rename curves (a "Left foot"
  curve stays on the left foot).
- A blend tree blends its clips' curves by their blend weights; a clip without a curve for that chain counts as 1.

Automated: `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.animation.edit.IkWeightCurvesTest" --tests
"com.pafoid.skate.engine.animation.graph.ClipIkWeightCurvesTest" --tests "com.pafoid.skate.engine.ecs.systems.IkClipCurveWeightTest"
--tests "com.pafoid.skate.editor.animation.clipeditor.AnimationEditorIkCurvesTest" --tests
"com.pafoid.skate.editor.ui.windows.animation.AnimationEditorWindowRenderTest" --tests "com.pafoid.skate.game.samples.FeatureShowcaseSmokeTest"`.
