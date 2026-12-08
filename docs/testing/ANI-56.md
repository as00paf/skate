# ANI-56: the skater's climb out of the water is animated

The skater controller (and the generic humanoid one) has a `climb_up` state. Climbing out of the swim basin now plays
the Mixamo climb (`parkour_climb_up`): the hands on the edge, a pull up, a knee on the top, then standing. Before, the
pose stayed in the swim clip while the body rose.

The climb clip and the dive-in carry their own movement, but gameplay already moves the body along it. These two
states now hold the hips in place on the body, even though the skater's Animator has no root motion. This is a new
state option, `pinRoot` in the controller file; the Animator window does not show it yet. So:

- The skater no longer rises 2 m above his capsule during the climb.
- The dive-in no longer flies ahead of the body. This fixes the dive from ANI-55 on the skater.

The other states (riding, walking, swimming) are unchanged: their hips still bob and crouch with the clip.

## Steps

1. Create a **new project** from the Skate game template and open **MainScene** (the swim basin, `docs/testing/GPL-29.md`).
2. Press **Play**, get into the basin (ride or walk in), swim to the north coping, face it and press **Space**.
   - Check: he grabs the edge, pulls himself up and stands on the floor. The climb plays as one move, with no swim
     pose while he rises.
   - Check: his body stays on the character all along. It does not rise above it and snap back, and does not sink
     into the wall.
3. If you held the board (R) before climbing, check that it is still in the hand on top. The arm holds it again after
   the climb.
4. Run (**Shift**) off the floor's edge into the basin and jump at the edge (GPL-29 step 10).
   - Check: the dive plays head first from the top of the jump and stays on the body. It does not shoot ahead and
     snap back.

Known limit: while climbing with the board, the carry arm holds it at the side over the climb's arm (the right hand is
on the grip, not on the edge).
