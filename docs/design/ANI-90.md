# ANI-90: parkour moves that flow into each other

**Status: awaiting approval.** Study only, no engine code. The reference video cannot be played here, so the standard is
a good third-person parkour game: speed is kept, no pose jumps, the next press is accepted early.

**In short:** three causes touch most moves: a new clip starts from a pose he was not in, presses during a move are
thrown away, and climbs hold him until their clip ends. The clips we have are enough.

Measured: 168 runs with the template's obstacles at 60 fps, running at 8 m/s: 33 single moves, 81 pairs, 54 early
presses. Swimming, shimmy and balance were not covered.

![Rows: vault, jump, wall run, swing](ANI-90/strips.jpg)

*Vault; jump (upright from the fourth picture); wall run (hovers over the top); swing (camera ends in his head).*

## Faults

"Pop" is the change in a hand's or foot's movement from one frame to the next; a steady run stays under 8 cm.

| # | What the player sees | Today | Target | Cause | Owner |
|---|---|---|---|---|---|
| 1 | Pose jumps when a move starts within 0.2 s of another | Pop 40 cm (jump), 94 (grab), 141 (bars); up to 111° | 15 cm, 20° | An interrupted fade restarts from the last clip, not from the pose shown | ANI |
| 2 | A kick as a fade ends | Pop 48 cm (vault), 35 (slide) | 10 cm | The last frame goes past the end of the fade; limb speed is not blended | ANI |
| 3 | Presses during a move do nothing | Jump ignored for the whole vault (0.37 s), climb (1.22), step (1.38), wall run (1.82); crouch ignored in the air | A press in the last 0.3 s works | Only a jump before a landing is remembered (0.15 s) | GPL |
| 4 | Climbs stop him, then he is at full speed in one frame | Time lost: wall run 1.57 s, grab and climb 1.39 s | Leaves when his feet are up; speeds up over 0.2 s | A climb lasts as long as its clip and ends at speed 0 | GPL |
| 5 | A 35 cm step stops a run | 8 to 0 m/s, 1.32 s lost | 0.1 s | The body hits it, then the slow step-up plays | GPL |
| 6 | The camera jumps on bars | 3.6 m in one frame (swing, into his head), 1.6 to 2.7 (bars) | 0.3 m a frame, never under 2 m away | The camera treats a thin bar as a wall | GPL |
| 7 | He snaps back after a roll | 2.5 m in one frame | 0.05 m | The clip's own travel is added to the body's | ANI |
| 8 | He hovers after a wall run | Feet 43 to 48 cm over the top, 0.4 s | 5 cm | Hips are held at standing height while he crouches | ANI |
| 9 | The vault surges and stalls | 12.5, 3.2, then 8.9 m/s (0.04 s lost in all) | 6.5 to 9.5 m/s | Its path follows the clip's timing | GPL |
| 10 | Hitches and snaps | Body still for one frame after a vault or side wall run; pulled 27 to 50 cm in a frame onto ladder, pole, bars | None; 15 cm | Handover between move and physics; a catch has no approach | GPL |
| 11 | Feet slide | Planted foot moves at 4.1 m/s in the run (51 %), 1.0 in the walk (40 %) | 15 % | The clips cover 3.9 and 1.5 m/s but are played as 8 and 2.5 | ANI |
| 12 | A jump has no push-off | Upright falling pose from the second frame; also 0.13 s of it on the ground after a climb | Push-off shown; never on the ground | Take-off lasts one frame; "in the air" outlasts the move | GPL, ANI |
| 13 | The head whips round | 60° at a start, 88 to 130° at an end, in one frame | 10° a frame | He looks back at the edge just passed; no limit on the turn | ANI |
| 14 | Always the same foot | Run restarts on the same foot after all 12 moves checked; wall run from the other foot: feet travel 113 cm in the fade, not 55 | 60 cm from any foot | Each clip starts at a fixed time | ANI |
| 15 | Smaller pose faults | Side wall run: hands jump 107 cm; slide: feet 20 cm in the floor; vault: arm whips 100° | 15 cm, 3 cm, 40° | A break in the clip; hips drop early; the hand lets go at once | ANI |

**Fine today:** jumping on from a landing, slide or roll; a side wall run keeps its speed.

**Tried, then removed:** a simple version of task 1 took grab from 94 to 9 cm, bars from 141 to 17, jump from 40 to 13
and the kick after a vault from 48 to 28.

## Proposed tasks, in the order a player feels them

1. **ANI:** fades start from the pose shown, keep its speed and end exactly (1, 2). Only characters without an animation
   controller need it. **Done (ANI-94)**: numbers and what is left in `docs/testing/ANI-94.md`.
2. **GPL:** remember jump and crouch for 0.3 s, leave climbs early, keep the speed (3, 4). Depends on question 1.
   **Done (GPL-154)**: numbers and what is left in `docs/testing/GPL-154.md`.
3. **GPL:** the camera ignores thin bars and never enters the head (6).
4. **GPL:** run over low steps without stopping (5).
5. **ANI:** poses that leave the body or break: roll, wall run top, slide start, side wall run, vault arm (7, 8, 15).
   **Done (ANI-95)**: numbers and what is left in `docs/testing/ANI-95.md`.
6. **GPL:** an even vault, soft catches, no hitches (9, 10). **Done (GPL-156)**: numbers and what is left in
   `docs/testing/GPL-156.md`.
7. **ANI:** feet that hold the ground (11). Depends on question 2. **Done (ANI-96)**: strips, numbers and what is
   left in `docs/testing/ANI-96.md`.
8. **GPL, then ANI:** a push-off for the jump, and no falling pose on the ground (12). **Done (GPL-157)**: strips and what is
   left in `docs/testing/GPL-157.md`.
9. **ANI:** enter and leave moves on the nearest foot, with mirrored clips (14). After task 7.
   **Done (ANI-97)**: numbers and what is left in `docs/testing/ANI-97.md`.
10. **ANI:** a limit on how fast the head turns (13). Small. **Done (ANI-97)**.

**Checking them:** `ParkourFlowTest` holds today's numbers for pop, head, camera and time lost in seven moves as
ceilings; each task lowers its own and adds a measure where one is missing (feet, hover, presses). `ParkourFlowCourses`
has the single moves, pairs and early presses. `ParkourFlow.record(run, folder)` writes the curves, and the scene and
input for a picture strip.

## Questions for the human

1. **When may he leave a climb?** Decided 2026-12-31: the first option.
   - **When his feet are on the top, if the stick is pushed (recommended).** Climb about 0.9 s instead of 1.2, wall run
     1.4 instead of 1.8. With the stick released, the 1.2 s climb you chose stays whole.
   - Play climbs faster, about 0.8 s: quicker, but the clips look hurried.
   - Keep them whole: he keeps stopping at each climb.
2. **How do the feet stop sliding in the run?**
   - **Keep 8 m/s, with steps up to 1.5 times faster and strides about 1.4 times longer (recommended).** The game plays
     the same.
   - Slow the run to about 6.5 m/s: less stretching, but jumps and the course play differently.
