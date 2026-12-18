# ANI-66: IK presets on any humanoid

Each IK preset (Humanoid walker, Skater, Parkour) now works on humanoids other than Mixamo ones. Three gaps were fixed:

- The LOOK chain's axis is now read in the character's space (+Z forward in the bind pose), not in the head bone's own
  axes. Before, rigs whose head bone is rolled (Unreal, Blender exports) turned the back or the side of the head toward
  the look target. On Mixamo rigs, whose head bone has no bind rotation, nothing changes.
- `neck_01` (Unreal mannequin) is recognised as the neck, so the Parkour spine chain resolves on Unreal rigs.
- Spine chains (CHAIN) are solved before limbs, so in Parkour the hands stay on the object while the body leans.

## Automated

`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.animation.ik.*"`. `IkPresetsOnAnyHumanoidTest` applies
every preset to two rigs: the Mixamo test humanoid and an Unreal-named rig of other proportions, with rolled bones,
twist bones and clavicles. Feet reach a 10 cm step, hands reach an object in front with their target rotation, the hips
reach their goal, and the face turns to the look target. `IkPresetsOnDefaultCharacterTest` still covers `james.glb`.

## Manual (editor)

1. Open the Feature Showcase. Select `[Animation] IK Setup (select me: IkSetup chains)` and turn on its IkSetup
   Preview.
2. Move `[Animation] IK target look` left and right in front of the character: the face follows it (not the back or
   the side of the head). Move `[Animation] IK target left foot` up: the left foot lifts onto it.
3. Select `[Animation] IK presets (select me: pick a preset)` and pick each preset in turn (Humanoid walker, Skater,
   Parkour): the IkSetup lists no problem chains for any of them.

Not run by the agent: an imported Unreal or Blender character in the editor (no such asset in the repo). With one, add
an IkSetup, pick each preset and check that it lists no problem chains, then repeat step 2 with its targets.
