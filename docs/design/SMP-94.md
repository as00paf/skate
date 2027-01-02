# SMP-94: Parkour, a course that tests every interaction with the environment

Status: approved. Everything but the look is built (12 rows, 167 stations, two lines, the yard); the limits below are
played, on Bullet.

**Proposal: keep today's course as it is and build a test area on its left, in the same scene: 12 rows, one per kind
of move, 167 stations, plus two free lines and an open yard.** Any station is a few key presses away. Every block
carries its move and size: green inside the limit, orange at it, red past it. Today's course has one comfortable size per
move, and nothing at a limit, at an angle, at a corner, on a slope or moving.

## 1. Limits today, and the variants to build

Limits come from the code with the Runner's settings (1.82 m tall, walks at 2.5 m/s, runs at 8). Those marked * were
measured in step 1, with a bar or wall moved a little between runs. **Bold** is past the limit. Sizes in metres.

| Row | State | Limit in the code | Course today | Variants |
|---|---|---|---|---|
| 1 Steps | Walk up, STEP_UP | Runs on over 0.45 (GPL-155). STEP_UP 0.25 to 0.45, up to 3 m/s. Stairs up to risers of 0.30 at a run; at a walk up to 0.25*, at 0.30 he stops: no room to stand on a 0.3 tread | Step 0.35, stairs 0.15 | Steps 0.10, 0.25, 0.30, 0.35, 0.44, **0.50**; stairs with risers 0.15, 0.25, 0.30 (run only), taken at 45°, and a turning flight |
| 2 Slopes, feet | Foot IK, slide off | Walks up to 50°. Feet reach 0.4 up or down, hips drop 0.1, foot tilts 35° | None | Ramps 15, 35, 50, **55°**; across a 20° and a 35° slope; one foot on a block of 0.1, 0.2, 0.4, **0.5**; rubble; stop, turn and walk on each |
| 3 Vault | VAULT | Height over 0.45 to 1.2, depth 1.0, within 45°, on its own from 4 m/s, else jump 0.56 to 1.04 before it; needs 1.5 to 2 of floor behind*. Past 45° he slides along the box and past it | 1.0 by 0.4 | Heights 0.5, 0.8, 1.15, **1.3**; depths 0.1, 1.0, **1.2**; turned 30, 45, **55°**; a beam above; a pit behind; floor 1 lower behind; two boxes **1.5**, 2 and 3 apart |
| 4 Walls | GRAB, CLIMB_UP, WALL_RUN | Grab over 1.2 to 2.2 from 0.52 away; after a jump up to 3.15*. WALL_RUN 1.4 to 2.2, from 4 m/s, jump 1.8 to 3.2 before it*, nearer he grabs. Top needs 1.75 of headroom, measured along its slope. 40° cannot be held | 2.0 twice, 1.8 | Heights 1.3, 1.45, 2.2, 2.3, 3.1, **3.3**; turned 30, 45, **55°**; 0.1 thin; top falling 20, rising 10, 20 and **40°**; headroom 1.8 and **1.6** |
| 5 Edges | HANG, SHIMMY, DROP | Edge at least 0.5 wide, level within 0.05; hops to one 1.5 beside or 1.8 above (GPL-168); 0.8 m/s | 2.0 wall, roof open on the right | Widths **0.4**, 0.5, 1.0; roof open on the left; outer and inner corner; 0.04 and **0.10** level change; a break of 0.5; edge falling 10°; a second ledge 1.8 above; jump back off a ledge, wall and ladder to **2** and **3** behind; get down from **2.2** and **3** |
| 6 Climbing | WALL_CLIMB, LADDER, POLE | Found within 0.8 and 60°; wall leans up to 17°, he climbs along it. 0.57, 0.60 and 0.92 m/s up; pole slide 6 m/s | 3.2 wall, 3.0 ladder, 6.0 pole | Walls 3 and 6, leaning 5 and 15°, roof over the top; ladders 3 and 6, met at 45, 60, **70°**, met from the top; poles 0.05, 0.15 and 0.5 thick; pole to a ledge 1.5 and 3 away; a wall 4 wide, climbed **sideways**; pole to a deck 1 ahead |
| 7 Overhead | BARS, SWING | Hands at 2.1, catch 0.6 around them, so an underside up to 3.6 with a jump*; bars 2.4 m/s; crosses a break up to 0.6 and steps off at the end (GPL-167); swing up to 97°, nothing is caught for 0.5 s after letting go | Bars 2.4, swing 2.6 over 5 | Bars at 2.2, 2.7, 3.6, **3.8**; a 90° bend; a 10° slope; breaks of 0.2 and 0.5; swing over 5, 7, 9; two swings 4 and 6 apart; swing to a ledge |
| 8 Low | SLIDE, CROUCH, CRAWL | Body 1.1 when down, 1.82 standing; crawls under 1.3. Slide from 4.5 m/s, 1.2 s, 7.9 long* | Slide 1.4, crawl 1.2 | Openings **1.05**, 1.15, 1.25, 1.35, 1.75, 1.85; slide tunnels 1, 4, 7, **9** long; slide at 30°, down a slope, off an edge; a bend while crawling; standing up under a roof |
| 9 Jumps | Jump, air grab, ROLL, hard landing | 1.0 high. Gap 2.2 walking, 7.75 running*; past that he falls and catches the far edge, up to 3 walking and 9 running*. Fall of 2.5 or more: roll when moving, else hard | None on their own | Gaps walking 2.0, 2.5 (caught); running 5, 7, 7.5 and 9 (caught), **11**; onto a block 0.5 and 1.0 higher; falls of 2.3, 2.6, 5, moving and standing; landing on a slope |
| 10 Beside, narrow | WALL_RUN_SIDE, balance | From 4 m/s, wall within 0.8 and 30°, 1.1 s, 8.4 of pit crossed*; kick 4 m/s out. Balances on ground under 0.5 wide | Wall on the right, pit 7; beam 0.3 | Pits 6, 8.4, **10** (falls, catches the edge), wall on the left and right; met at 15, 30, **40°**; two walls 3 apart to kick between; beams 0.1, 0.3, 0.45, **0.55**; a bend; a sloping beam |
| 11 Water | All swim states, climb out | Swims from 1.08 deep, wades again under 0.81; dives in from 3 m/s with 2.0 of water; climbs out 0.9 above the water, at 1.0 the waves decide*; 20 s of breath | 3.0 deep, edge 0.3 | Depths 0.8, 1.1, 1.9, 2.1, 3.5; edges 0.3, 0.9, **1.1**; a 15° beach; under-water tunnels 4 and 8; a roof 0.3 above the water; current 1 and **3 m/s** |
| 12 Moving | Any of them | Carried when standing on a kinematic body (PHY-110); holds do not follow (section 5) | None | Platform at 1 and 3 m/s, lift, moving vault box, moving ledge, rising slide bar, moving bars, a crate that can be pushed |

Rows 3, 4, 8, 9 and 10 are met walking and running from the same pad: Shift is the only difference.

## 2. Top view

The start is at the bottom and running is upward (-Z). Today's course is untouched, and its right side stays open: a
test falls off it.

```
 x -160              -110 -106                              -16   -10    10
     +--------------------+ +-------------------------------+     +------+  z -248
     |                    | | 12 Moving                     |     | Goal |
     |  YARD  50 x 80     | | 11 Water                      |     |      |
     |  free running      | | 10 Beside, narrow             |     |      |
     |                    | |  9 Jumps                      |     |today's
     +--------+-----------+ |  8 Low                        |     |course|  z -120
              |  B  |  A  | |  7 Overhead                   |     |      |
              |     |     | |  6 Climbing                   |     | 17   |
              |FREE LINES | |  5 Edges                      |     |stations
              |100 long,  | |  4 Walls                      |     |      |
              |10 wide    | |  3 Vault                      |     |      |
              |each       | |  2 Slopes, feet               |     |      |
              |     |     | |  1 Steps                      +--6--+      |
              +-----+-----+ +-------------------------------+bridge Start|  z 0
            x -130  -120  -110

 One row: 90 wide, 20 deep, up to 18 stations 5 apart (water: basins 8 to 16 wide)

  pad and label    o     o     o     o      facing the block
                   5 to 8 of run-up (full speed takes 1)
  blocks 3 wide  [0.5] [0.8] [1.2] [1.3]    2 free between them
                   up to 11.5 of obstacle, then room to stop
```

**Yard** (z -110 to -190): blocks rising by 0.3 from 0.3 to 3.3 with gaps of 1 to 7, a wall corner, a climbing wall, a
wall to run along, two poles, two ladders, bars, a swing, stairs, a beam, boxes and bars to vault, slide and crawl, and a
pool under a tower, so every move can follow every other.

## 3. Getting to a station

- **Keys:** `1` to `9`, `0`, `-`, `=` go to rows 1 to 12, Page Down and Page Up to the next and previous station, `L` to
  line A, line B, the yard, then today's start. Gamepad: D-pad up and down for rows, left and right for stations. All
  are project actions, so they can be rebound.
- **R** goes back to the last pad, and so does falling into a pit. On today's course R restarts, as now.
- The HUD says what should happen, for example *3.4 Vault 1.3: too high, he stops*.

## 4. Free lines

Run at 8 m/s; each number is the free floor in metres before the next move. ANI-90 can use both as they are.

- **Line A, ground (12.3 s):** 10, vault 1.0, 5, slide under 1.4, 7, vault 0.8, 5, jump a gap of 5, 6, run up a 2.2
  wall, 4, stairs up to 2.7, 3, run off and roll (12 to the next pit), run along a wall on the right over 7, 6, the same
  on the left, end.
- **Line B, height and water (21.8 s):** 10, run up a 2.2 wall, 6, jump a gap of 5, 3, beam 0.3 wide and 6 long, 4,
  swing over 5, 10, monkey bars over 6, 3, ledge 2.0 up, 5, dive 4.2 down into 3.5 of water, swim 20, climb out 0.6,
  end.

Tuned in play so that no move waits for the one before: a swing let go early flies about 10, and a dive with the stick
forward goes to the bottom, so he needs about 12 to come up again. The slide ends just before the second vault. On the
beam he walks, whatever the player presses. Neither line needs a workaround for a known fault. `ParkourLines.kt` holds
the pieces, and its `marks` give the distance of each move from the first one.

Seen on the lines, not blocking them: he shows the balance pose for one frame when he jumps off the edge of the gap, and
rolls after climbing out of the pool though he did not fall.

## 5. What the engine cannot do yet

Found by reading the code, not by playing. The stations are built all the same, to show it.

- Row 12: PHY-110 carries a character that stands on a moving platform, on both backends. Drive platforms and the lift
  with a Kinematic body's `linearVelocity` and `angularVelocity`, not its transform; the row is also PHY-110's demo and
  human test. GPL-153: a hang, climb or bar hold follows its object.
- Row 1: GPL-155 took away the stop at steps of 0.30 to 0.45 in a run. A walk still stops at stairs with risers of
  0.30. GPL-158: stairs met at 45° are run as well as walked.
- Row 4: corrected by GPL-158, he climbs onto tops that rise 10 and 20° (4.12, 4.16).
- Rows 5 to 12, seen when building them; each station expects today's result, so a fix shows as a failing check:
  - 5.5, 5.6: corrected by GPL-166, he goes round outer and inner corners.
  - 5.8, 5.9, 5.11: corrected by GPL-168, jump hops to the ledge beside or above.
  - 5.17, 5.18, 6.11: corrected by GPL-169, crouch at the edge gets down onto it or its ladder.
  - 6.3, 6.4: corrected by GPL-162, he climbs along a leaning wall and gets onto the top.
  - 7.6: corrected by GPL-162, the end of monkey bars is no ledge.
  - 6.18, 7.7, 7.8: corrected by GPL-167, he steps from the pole onto the deck, over the break and off the bars' end.
  - 7.9 to 7.11: corrected by GPL-162, let go in the forward half of the swing he lands 5 to 10 m from the bar.
  - 12.6, 12.8: corrected by GPL-153, he goes along with the ledge and the bars.
  - 12.9: corrected by GPL-162. The crate was not the cause: on Bullet short rays missed the wide floor now and then.
  - Row 11 and line B: with the shipped clip `swim_dive_in` the dive carries him 3 m backwards, so the Runner has the other
    swim clips but not this one. The dive follows the built-in arc and shows the jump pose until the clip is right.
  - Corrected by GPL-162: put back on a pad by `teleport` he stands still at once.
- SMP-97: 5.12 to 5.18 and 6.17 are ANI-92's moves that had no station. 6.17: corrected by GPL-170, he climbs sideways.
- On Jolt (a project uses Bullet unless it chooses Jolt) six stations end elsewhere than their labels say. Three sit
  exactly on a limit, so rounding decides, and the character is not tuned for them:
  - 2.3: the ramp is 50° and so is the steepest slope he walks. Jolt stops him at its foot; 49.9° he climbs. Bullet calls
    it too steep as well, but its capsule is pushed up it all the same.
  - 3.14: the box is 0.4 deep and the sensor looks for its end every 0.1, so one ray runs down the far face. Jolt's misses
    it (depth 0.35: he just fits between the boxes and vaults), Bullet's hits (0.45: the second box is in the way).
  - 10.6: a wall met at 30° is the limit of a run along it. On Jolt he does not start the run.

  Three are the Jolt backend's, shown by `CharacterCeilingTest` once it runs on JOLT too:
  - 8.6: Jolt's character needs 4 cm more headroom than its height, twice its padding. He is 1.82, the opening 1.85.
  - 11.10, 11.11: his head meets the edge of the tunnel's roof. Jolt takes the edge for an upright wall and he stays there;
    on Bullet he slides under it.
- Corrected by GPL-172: 2.6, on a slope across his way he went on falling off the edge before it and slid down. 6.16: he
  lands on the ledge at once on Jolt and grabs its edge on Bullet, 9 cm apart; the scenario's stick then walked him off the
  far side, so it now lets go earlier. 4.11, 7.13 and 11.4 were equal already.
- ANI-93: foot IK reads the speed only from a `RigidBody3D`, and the Runner has a `CharacterBody3D`. The speed is
  always 0, so foot IK never fades out when he runs (rows 1 and 2).
- SCR-93: scripts cannot read the traversal, posture and swim states, nor why a move was refused. With that, the HUD
  shows the reason (too high, too far, too steep an angle) and a scenario can check the state.

## 6. Which scenario checks what

The stations are data in `ParkourLab.kt` and its row files. A purple block has a `LabMotion`, which `mover.kts` plays.
A block is measured from the middle of the obstacle's face on the floor: x right, y up, -z ahead. A station has its blocks, the goal box his feet must end in and the drives, the keys its
scenario presses, in frames from the pad.

Headless files in `Scenarios/`, run by `skate test`: one per row, `lab-01-steps` to `lab-12-moving`. Each uses the tester's own keys and plays every station of its row. `lab.kts` logs `PASS` or `FAIL` per
station: he ended over the block, on it or, past the limit, in front of it and able to walk away. Stations of section 5
expect today's result, so a fix shows as a changed check. The lines have no scenario
file: its presses are at fixed frames, so any faster or slower move would break the rest of the line, and ANI-90 will
change most of them. `ParkourLinesTest` presses by place instead, and checks the order of the moves, the end and the
time; it also does every move once in the yard. Today's stations keep their tests. The 12 files are about 52,000 frames,
and CI plays every station: `ParkourLabRowsTest.kt` has four classes, rows 1 to 3, 4 to 6, 7 to 9 and 10 to 12, which CI's
shards share. On Jolt `ParkourLabHoldsOnJoltTest` plays rows 1, 4, 5, 6 and 9, and two more classes rows 7 and 12.
Together in one run they took 14 to 44 s each (31 December 2026); the first ones also compile the scripts.

## 7. Build order

1. Done: ground, teleport, labels, rows 1 to 4 and their scenarios; the values marked * measured.
2. Done: lines A and B and the yard, first because ANI-90 needs them.
3. Done: rows 5 to 12 and their scenarios.
4. Done: the look. `ParkourTiles` writes the ground of the course and the test area as one model with 1 m tiles; the floor's
   entities keep only their colliders. Haze, dark panels behind the HUD's lines, 1% low 88 fps at 1920 x 1200.

Each step can land on its own.
