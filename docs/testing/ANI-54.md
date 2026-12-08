# ANI-54: one-arm board carry (GPL-29 slice a3)

When the skater holds the board (recalled with **R**, GPL-71), the right arm now holds it. The hand stays just above
the right hip and the elbow bends back a little, while the rest of the body keeps playing its clip:

- **Walking and running:** the left arm still swings. The right arm stays at the side, so the board no longer swings
  with the walk.
- **Swimming:** the right arm keeps the board along the body, also when the swimmer pitches underwater. The left arm
  keeps the stroke.
- **Fade:** the arm takes a quarter of a second to come to the grip and to go back to the clip when the board is put
  down (getting on, a bail).
- **Other hand:** if **Mount Rider › Carry Socket** is `leftHand`, the left arm holds it instead. Any other socket
  gets no arm pose.

## Steps

1. Create a project from the Skate game template (or open one) and open **MainScene**. Press **Play**.
2. Get on the board (E), get off (E), walk 10 m away and press **R**.
   - Check: the board is in the right hand, held at the side, and the right arm is still. The left arm swings as you
     walk and run.
   - Check: the arm moves into place smoothly, with no pop.
3. Press **E**.
   - Check: the board drops under the feet and the right arm is free again, smoothly.
4. Stop Play. Set up the water as in `docs/testing/GPL-71.md` step 6 (a Water 4 m deep at Position Y 2.5; on the
   Skater, **Water Response = Swim** and a **Swim** component). Press **Play**, walk into the water and press **R**.
   - Check: at the surface and underwater, the right hand keeps the board along the body. The left arm keeps
     swimming. Diving and swimming down, the board tilts with the body.
5. Optional: stop Play, set **Mount Rider › Carry Socket** to `leftHand`, press Play and recall.
   - Check: the left arm holds the board now and the right arm swings.

Known limits:

- **Board placement:** the board's place and angle in the hand come from **Carry Offset** and **Carry Rotation** on the
  Mount Rider (gameplay, default zero). If the board sits oddly in the hand or goes through the leg, tune those two
  fields.
- **Not covered:** parkour moves and the board's own collisions while carried (it collides with nothing).
