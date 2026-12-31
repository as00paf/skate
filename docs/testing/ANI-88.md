# ANI-88: IK targets per character, and clips for a custom skeleton

## What changed

- **IK targets:** a chain reaches for the nearest object with its target's name: under the character, then under its
  parent, and so on up to the scene. It used to take the first one in the scene. The line that the editor draws from a
  selected target to its limb follows the same rule.
- **Several clips in one file:** each keeps its own name, also after the scene is saved and opened again, and in an
  exported game. A file with one clip still gives it the file's name.
- **A clip for bones the character lacks:** the refusal lists the bones, and `--skipMissingBones true` applies the clip
  without them.
- **AI kit** (skate-animation): how a target is chosen, how a script changes it, and what happens to the hips.

## Steps

Create a new project from the **Feature Showcase** template, then close the editor. Copy the engine's
`assets/Animations/Parkour/QuaterniusCrouch.glb`, which holds two clips, to the project's `Assets/Animations/`. In a
terminal in the project's folder:

```bash
WALKER="[Animation] Area/[Gameplay] Walker (engine components only)"
apply() { skate op animation.apply . --scene FeatureShowcase --entity "$WALKER" --animation Assets/Animations/QuaterniusCrouch.glb "$@"; }
```

1. `apply --name Nope`
   - Expected: it fails, and the message ends with `(has: Crouch_Idle_Loop, Crouch_Fwd_Loop)`.
2. `apply --name Crouch_Fwd_Loop`
   - Expected: it fails, and the message lists the 12 bones the Walker lacks, from `LeftHandIndex4` to `RightToe_End`.
3. `apply --name Crouch_Fwd_Loop --skipMissingBones true`, then the same with `--name Crouch_Idle_Loop`
   - Expected: both work, and `skippedBones` lists the 12 bones.
4. Open the project in the editor and select the Walker (search for "Walker" in the Hierarchy).
   - Expected: its **Animator** lists both `Crouch_Fwd_Loop` and `Crouch_Idle_Loop`.

Two characters with the same target names: unit tests cover them (`IkSetupSystemTest`); CrashBang's riders will show them
(CB-16).
