# GPL-71: board recall (GPL-29 slice g5)

> GPL-152 removed the dust puffs, moved the board to the hand of the stance and made getting on a throw: see `GPL-152.md`.

A character with a **Mount Rider** can now call its board (or any mount) into its hand, wherever the board is:

- **Recall:** **R** on the keyboard, **Y** on the gamepad (rebindable: *Recall Board* in the input settings). While on
  foot or swimming, not riding and not already holding it, the board appears in the right hand at once, with a small
  dust puff where it was and another in the hand.
- **Gamepad Y is shared with Mount / Dismount** on purpose. Near the board, Y gets on it as before. Far from it, Y
  recalls it. Holding it, Y gets on it. One press never does both. On the keyboard, E mounts and R recalls
  (with a weapon in hand, R reloads the weapon instead; see `docs/controls.md`).
- **Getting on from the hand:** the mount key (E / Y) while holding the board drops it under the feet and gets on.
- **Carrying:** the board stays in the hand while walking and while swimming; it collides with nothing and does not
  float.
- **Into deep water while riding** (Player Controller › Water Response = Swim, with a Swim component): the rider falls
  off and swims; the board floats where it fell and stays there until recalled.
- **A bail** drops a held board where the character is. **A respawn** leaves a board that was not ridden where it
  is; a ridden board comes back with the rider as before.

New fields on **Mount Rider**: **Carry Socket** (default `rightHand`), **Carry Offset**, **Carry Rotation**, and a
read-only **Carried** row under Runtime. Without a skeleton or that socket the board is held at the right side, 1 m
up. The on-foot control hint now says "R recall the board" (keyboard) and "Y get on or recall the board"
(gamepad).

Not in this slice: the one-arm carry walk (ANI a3), the skater's default Water Response (Swim comes in g6) and the
Feature Showcase basin (t1). The skater still bails in water by default, so steps 6–7 switch it to Swim by hand.

## Steps

1. Create a project from the Skate game template (or open one) and open **MainScene**. Press **Play**.
2. Get on the board (E), ride a few metres, get off (E) and walk 10 m or more away.
3. Press **R** (or gamepad **Y**).
   - Expected: a dust puff where the board was; the board is now in the skater's right hand, with a puff there.
4. Walk and run around.
   - Expected: the board stays in the hand. Walking into a wall or another object, the board does not knock anything.
5. Press **E** (or **Y**).
   - Expected: the board drops under the feet and the skater is on it, ready to push.
6. Stop Play. Add a water about 3 m deep (**GameObject › Water**, Size X and Z 20, Depth 4, Position Y 2.5, on
   flat ground). Select the Skater: set **Player Controller › Water Response** to **Swim** and add a **Swim**
   component (Add Component › Gameplay › Swim). Press **Play**.
7. Ride the board into the water.
   - Expected: the skater falls off and swims (it may enter underwater: hold Space to rise); the board floats where
     it fell and stays there.
8. Swim away from the board and press **R** (or **Y** far from it).
   - Expected: puffs at both ends, the board is in the hand, and it stays there while swimming (also underwater).
9. Swim out of the water, then press **E**.
   - Expected: the board goes under the feet and the skater rides off.
10. Hold the board (R), set **Water Response** back to **Bail**, and walk into the water.
    - Expected: the skater bails; the board drops where the skater was (and floats); after the respawn the board is
      still there, until you press R.
11. Stop Play and open **Tools › Test Input...**, **Input Bindings**: *Recall Board* is listed under Actions with R
    and gamepad Y, and can be rebound.

## Headless checks

`MountRecallTest`: recall on land with the puffs and one `MountRecalled`; no recall while riding; the shared Y rule;
mounting from the hand puts the board under the feet; a bail drops it; a respawn leaves a distant board; riding into
deep water drops the rider off, the board stays a free floating body until recalled, then swims along in the hand;
R and Y are bound by default, R is shared only with the weapon reload and Y only with the mount toggle; with a weapon in
hand one press of R only reloads, without one it only recalls.
