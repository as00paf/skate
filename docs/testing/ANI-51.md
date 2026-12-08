# ANI-51: Mixamo parkour and skate clips

The Mixamo clips you downloaded are now engine clips. The FBX files are not in the repository.

- **Parkour:** each parkour move (vault, ledge grab, hang, shimmy, climb up) plays its own clip.
- **Skate:** the skater's push and ollie play the Mixamo clips instead of the procedural poses.
- **Riding:** the new riding clip (`skate ride`) ships, but the skater still rides with `skate riding`. See step 9.

To build the clips again (only needed when the downloads change), run `tools/scripts/mixamo_parkour.sh` from WSL. It
reads `~/mixamo/parkour`.

## Parkour

1. Create a **new** project, open the **Feature Showcase** scene and go to the Animation area.
2. Find the row of five characters between the first row and the IK row. They are named
   `[Animation] Parkour state: VAULT`, `GRAB`, `HANG`, `SHIMMY` and `CLIMB_UP`, left to right.
   - Check: each one plays its move in place: a vault, a jump up to a hang, a hang idle, a sideways hop, and a
     climb up.
   - Check: none of them slides away and snaps back. The root is pinned.
3. Press **Play**. Select **[Gameplay] Walker (engine components only)** and drive it with the keys in
   `docs/testing/GPL-56.md`.
4. Run into **[Animation] Vault box (run into it, or jump near it)**.
   - Check: the vault clip plays while the body goes over the box.
   - Check: the character does not fly ahead of the body or end up above it.
5. Face **[Animation] Ledge wall (jump near it: hang, shimmy, climb up, drop)** and press **Space** close to it.
   - Check: the jump-to-hang clip plays, then the hang idle.
   - Check: the hands are near the top edge.
6. Press **A** or **D**.
   - Check: the shimmy hop clip plays while the body moves along the edge.
   - Check: the clip always hops the same way. A left hop clip ships, but gameplay does not pick it yet.
7. Press **W**.
   - Check: the climb clip plays while the body rises onto the top.
   - Check: the character does not rise twice as high as the wall.

Also shipped, but no gameplay state plays them yet (they need gameplay work): `parkour_step_up`, `parkour_wall_up`,
`parkour_wall_down`, `parkour_ladder`, `parkour_wall_run_climb`, `parkour_vault_2`, `parkour_shimmy_left`,
`parkour_braced_hop_right`, `parkour_ledge_drop`, `parkour_jump_down`, `parkour_roll_to_run`, `parkour_rope_swing` and
`parkour_run_and_swing`. They are engine files under `engine:Animations/Parkour/Mixamo/`; nothing to check for them
here beyond the unit tests.

## Skate

8. Open the new project's main scene, press **Play**, walk to the board and press **E** (gamepad **Y**).
   - Hold **W**. Check: the Mixamo push plays, with the back foot kicking.
   - Press **Space** while rolling. Check: the Mixamo ollie plays, a crouch and pop with the arms up. Then the land
     pose and riding return.
   - Check: the console has no `Controller` errors.
9. Optional, riding stance: open the Animator window on the skater's controller and set the `ride` and `ride_idle`
   motions to `skate ride` (add the clip `engine:Animations/Skate/skate_ride.skanim` to the controller's clips).
   - Check: the stance looks right on the board.
   - If it does, tell the lead, and the new clip can replace `skate riding`.

Known limits:

- The push foot is still placed by the foot IK's push timing (lift, plant and return fractions on the FootIk
  component). If the planted foot slides, tune those fractions.
- Rolling off a ledge also plays the ollie, as before (gameplay has a single AIR state).
