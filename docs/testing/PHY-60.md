# PHY-60: per-body gravity scale (GPL-29 slice p1)

`RigidBody3D` and `CharacterBody3D` have a new **Gravity Scale** row: it multiplies the world's gravity on that body.
1 is normal and 0 means no gravity; values below 0 pull upwards. It works on Bullet, Jolt and Simple, is saved with
the scene, and changes apply at once, in Play too. The swim system (GPL-29 g1) will set it to 0 while swimming.

## Steps

1. Open a scene and add two crates 5 m above the ground: `RigidBody3D` (Dynamic, mass 10) and a Box Collider each.
   Set the first crate's **Gravity Scale** to 0 (hover the row: EN and FR tooltips).
2. Press Play. Expected: the first crate hangs in the air and the second falls as before. Nudge the hanging crate by
   pushing another body into it: it drifts in a straight line and does not fall.
3. Still in Play, set the hanging crate's Gravity Scale to 1. Expected: it falls at once. Set the other crate's to −1
   while it rests on the ground. Expected: it rises.
4. Stop, save the scene, reopen it. Expected: the values you set before Play are kept.
5. On a character with a `CharacterBody3D`, set Gravity Scale to 0 and press Play, then walk off a ledge. Expected:
   the character walks on at the same height instead of falling. Set it back to 1: it falls.
6. Optional: switch the project's physics backend (Project Settings › Physics) to Jolt, then Simple, and repeat
   step 2.

## Covered headlessly

`GravityScaleTest`, on Bullet, Jolt and Simple:
- a body at 0 holds its height while one at 1 falls ½ g t²;
- changing the scale at runtime releases the held body, and the falling one coasts at its current speed;
- a body at 0.5 follows a later world gravity change;
- a character at 0 hangs in the air until its scale goes back to 1;
- the field is saved for both components.
