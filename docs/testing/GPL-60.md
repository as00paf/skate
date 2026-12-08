# GPL-60: on-foot gameplay on a Character Body (PHY-19 §5.4, slice 19f)

The on-foot gameplay systems now drive a **Character Body** as well as a Rigid Body 3D:

- **Ground probe:** the probe skips the player's own body. On Jolt, where the character is native, standing, slope
  and normal come from the character. On Bullet and Simple the character is a capsule, and the probe works as before.
- **Locomotion:** walk, run and jump set the character's velocity. The crouch action makes the body crouch. While
  crouched, the walker moves at **Crouch Speed Scale** × its speed. This is a new Locomotion field, default 0.5, with
  EN/FR tooltips.
- **Respawn and traversal:** water respawn, vault, mantle and ledge moves place the character's feet.

The **skater keeps its Rigid Body 3D**: human decision 6 (PHY-19 §5.4) keeps it for the board mount and net
prediction. MainScene has no walker, so nothing changes there. The FeatureShowcase walker moves to a Character Body
in slice 19g (TLG). Until then, swap its body by hand to try this.

## Steps

1. Open the **FeatureShowcase** sample. Select **[Gameplay] Walker (engine components only)**. Remove its **Rigid
   Body 3D** and its **Box Collider 3D**, then add a **Character Body** (Add Component). On its **Input State**
   component, set **Source** to **Local**.
   - Expected: the Locomotion component has a **Crouch Speed Scale** field (0.5), with a tooltip.
2. Open **Project Settings** and set **Physics backend** to **Bullet**. Press **Play**.
   - Expected: the walker stands on the floor without sinking or bouncing.
3. Walk (WASD) and run (Shift).
   - Expected: the walker moves along the camera's forward at walk speed, and faster when running. It stays on the
     floor.
4. Jump (Space).
   - Expected: it leaves the ground and lands again, and it can walk on after landing.
5. Hold **crouch** (Left Ctrl) while walking.
   - Expected: the body crouches and the walk slows to about half speed. Release: it stands up and walks at full
     speed again.
6. Walk into the water (if the scene has some) or off the edge.
   - Expected: after the respawn delay the walker comes back to where Play started, standing.
7. Stop. Repeat steps 2 to 6 with **Physics backend** set to **Simple**, then to **Jolt**.
   - Expected: the same on every backend. On Jolt the walker also climbs low steps and holds on slopes by itself.
8. Stop.
   - Expected: the scene is as it was before Play.

## Not covered here

- The skater, the skateboard and MainScene: unchanged, still on Rigid Body 3D (decision 6).
- Projects that already exist keep their walker's Rigid Body 3D (rule 8). Swap it by hand as in step 1.
