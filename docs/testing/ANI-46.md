# ANI-46 test steps (HIPS and CHAIN IK kinds, parkour slice i3)

The **IkSetup** component has two new chain kinds:

- **Hips**: moves one bone (the hips by default), and everything under it, toward the target, at most **Max reach**
  metres. Traversal uses it to hold the hips against a wall while hanging from a ledge.
- **Chain**: bends a run of bones, from **Chain start** to **Chain end** (the spine to the neck by default), so its
  end leans toward the target. Each joint bends at most **Max bend** degrees. The bones between the start and the end
  are found on the rig, so the same chain fits rigs with two or three spine bones. Traversal uses it to lean the spine
  over a vault.

A new **Parkour** preset sets up both feet, both hands, the hips, the spine and a look, all on goals that the
traversal gameplay (GPL-56) will set. Nothing moves until gameplay sets those goals.

Scene: **Feature Showcase**, Animation area, back row, at the right end:

- `[Animation] Hips and spine IK (Play: hips back, spine leans forward)`: an idle character with a Hips chain and a
  Spine chain.
- `[Animation] Hips target`: behind the character at hip height, a little low.
- `[Animation] Spine lean target`: in front of the character, at chest height.

A Feature Showcase project made before this change does not have them: create a new one.

## A. The showcase character

1. Open the Feature Showcase project and scene. Press **Play** and look at the hips and spine IK character.
   - Check: its hips sit back and a little lower than the other idle characters' hips, and its upper body leans
     forward toward the lean target. The feet and the head follow (they hang under the hips and spine).
2. Stop. Select the character and tick **IK preview** in its **IkSetup** component.
   - Check: the same pose shows without Play.
3. With IK preview on, select `[Animation] Hips target` and drag it with the move gizmo.
   - Check: the hips follow it. Dragged far away, they stop about 0.4 m from where they start (**Max reach** is 0.4).
4. Drag `[Animation] Spine lean target` around.
   - Check: the upper body leans toward it, bending smoothly through the spine. Its bend stays limited: it never folds
     in half.
5. Untick **IK preview**.

## B. The inspector

1. Select the character and open its **IkSetup** component, then the **Hips** chain.
   - Check: **Kind** is **Hips**. There is one **Bone** row (Hips), then Target, Goal, Weight, Blend time, **Max
     reach**, Enabled. There is no Pole, Align rotation, Max angle or Axis.
2. Open the **Spine** chain.
   - Check: **Kind** is **Chain**, with **Chain start** (Spine) and **Chain end** (Neck) rows and a **Max bend** row.
3. Set **Max bend** to 5 (with Play or IK preview on).
   - Check: the lean becomes much smaller. **Ctrl+Z** brings back 40.
4. Change the Spine chain's **Chain end** to **Left Hand**.
   - Check: the **Chains not set up** section shows the chain, saying the hand is not under the spine. Undo it.
5. Change a chain's **Kind** from the list, through all four kinds.
   - Check: the bone rows change to fit the kind (three for Limb, one for Look and Hips, two for Chain). Each change is
     one undo step.
6. Add a new IkSetup to another character and pick the **Parkour** preset.
   - Check: it gets Left foot, Right foot, Left hand, Right hand, Hips, Spine and Look chains, with goals `left foot`,
     `right foot`, `left hand`, `right hand`, `hips`, `lean` and `look`. The character does not move (no goal is set).
7. Hover **Kind**, **Max reach**, **Max bend**, **Humanoid bones** and the preset list.
   - Check: each has a tooltip that explains the new kinds.
8. Switch the editor language to French.
   - Check: the kinds read **Bassin** and **Chaîne**, the preset **Franchissement (parkour)**, the rows **Début de la
     chaîne**, **Fin de la chaîne**, **Portée max**, **Flexion max**, and the tooltips are in French.
9. Save the scene and reopen it.
   - Check: the chains keep their kind, Max reach and Max bend.

## C. Nothing else changes

1. Press **Play** and look at the other IK characters (feet on targets, look-at, the IK weight curve walker).
   - Check: they behave as before.
2. Open **MainScene** and ride.
   - Check: the skater's feet stay on the board and the hand grabs work as before.

Automated:

- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.animation.ik.IkSetupTest"`: Hips binds and moves the
  hips (and the body) onto the goal within its reach; Chain fills in the spine bones and leans toward the goal; bad
  chains are reported; the Parkour preset sets up on the bundled James rig; constraints are removed with their
  chains; save and load keep the new kinds and fields.
- `IkSetupInspectorTest` (bones per kind, ranges, every label and enum in EN and FR) and
  `IkSetupInspectorRenderTest.IkSetupInspector_HipsAndChainKinds_DrawWithTranslatedStrings` (headless ImGui).
- `FeatureShowcaseSmokeTest.Showcase_Animation_HipsAndChainCharacterLoadsItsChains`.
