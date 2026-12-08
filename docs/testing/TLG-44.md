# TLG-44: the Showcase Walker on a Character Body (PHY-19 §5.5, slice 19g)

The Feature Showcase's **[Gameplay] Walker (engine components only)** in the **Animation** area now has a
**Character Body** instead of a **Rigid Body 3D** with a **Box Collider 3D**. The capsule is 0.25 m in radius and
1.82 m tall (the james model's height), and its mass is 80 kg. The walker keeps the rest of its setup:

- the same spot, and the same vault box and ledge wall beside it;
- Input State source **None**, so it stands still while WASD flies the camera;
- its Traversal (vault, ledge) and locomotion components.

**Not in this task: the "Take control" toggle** (PHY-19 §5.5). The engine has no feature that hands WASD to a character
and switches to a follow camera at runtime, and the showcase uses engine features only. The toggle waits for that
feature. Until then, set the source to **Local** by hand, as before.

Only **new** showcase projects get the Character Body. An existing showcase project keeps its old walker (rule 8).

## Setup

1. `.\gradlew.bat run`, then **File > New Project** with the **Feature Showcase** template.
2. Open the `FeatureShowcase` scene and click **Animation: front row, right** in the overlay legend (top left) to fly to the area.
3. Select **[Gameplay] Walker (engine components only)**.
   - Expected: its components include **Character Body** (Radius 0.25, Height 1.32, Mass 80) and no **Rigid Body
     3D** or **Box Collider 3D**.

## Steps

1. **Bullet (the project's default backend).** Press **Play** and wait two seconds.
   - Expected: the walker stands on the floor, upright, where it was. It does not sink, bounce, tip over or slide.
2. **Walk.** Select the walker and set its Input State **Source** to **Local**. WASD now moves both the walker and
   the camera: turn the view so the walker is in sight. Walk with W, run with **Shift + W**.
   - Expected: the walker walks along the camera's forward direction, then runs. It stays on the floor and plays its
     walk and run clips.
3. **Jump** with **Space**.
   - Expected: it leaves the ground and lands again, then walks on.
4. **Crouch** by holding **Left Ctrl** while walking.
   - Expected: the walker slows to about half its walk speed. Release Ctrl: it walks at full speed again.
5. **Vault and ledge.** Run (**Shift + W**) straight at **[Animation] Vault box**. Then jump near the face of
   **[Animation] Ledge wall** (to the walker's left).
   - Expected: it vaults the box and lands beyond it, and it grabs the wall's top edge and hangs. These are the same
     moves as before (docs/testing/GPL-55.md and GPL-56.md).
6. Press **Stop**.
   - Expected: the walker is back at its spot with source **None**.
7. **Other backends.** Open **Project Settings** and set **Physics backend** to **Simple**, then repeat steps 1 to 4.
   Do the same with **Jolt**.
   - Expected: the same results on each backend. On Jolt the walker also walks up low steps and holds on slopes by
     itself.

## Automated

`.\gradlew.bat :test --tests "com.pafoid.skate.game.samples.*"`:

- `FeatureShowcaseWalkerTest.Walker_HasTheEngineCharacterComponentsAndNoGameComponent`: the walker has a Character
  Body as tall as the model, and no Rigid Body 3D or Box Collider 3D.
- `FeatureShowcaseWalkerTest.Walker_StandsWalksAndJumps_OnItsCharacterBody_OnEveryBackend` puts the showcase's own
  walker on a floor on **Bullet, Simple and Jolt**, with the engine's physics, ground probe, respawn, locomotion and
  motion systems. On each backend it settles standing on the floor, reaches walk speed toward -Z, then jumps and
  lands standing.
- `FeatureShowcaseSmokeTest.Showcase_Gameplay_WalkerStandsOnItsCharacterBody` creates a project and loads the saved
  scene. It plays 5 s with real Bullet and checks three things: the walker keeps its Character Body, the physics
  world holds it, and it stands on the floor where it was placed.
- `ShowcaseCoverageTest`: Character Body is no longer in the "no demo" list.
