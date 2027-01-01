# ANI-92: the missing parkour moves

**Status: approved on 2026-12-31, with the recommended answers of section 7.** Study only, no code. Read from `agents/gameplay` (0840b89f0) and the course on `agents/samples`
(d2b08aa6c). Nothing here was played. Lengths are in metres.

**In short:** no new button. Jump, crouch and the stick start every move. Most of the work is code: corners, bar ends and the
pole need no clip. Four clips must be made (jump back, hop up, get down, climb sideways) and one shipped clip is unused (hop
right). Ten tasks of about half a day; each lands alone, because a move first ships with a clip we have.

## 1. The moves: today, and the clip

| Move | Code today | On the course | Clip |
|---|---|---|---|
| Shimmy round an outer corner | The edge ends there: `LedgePlanner.shimmy` stops the hands | 5.5 expects "hangs at the corner" | **Have:** `shimmy_left/right`, hands by IK |
| Round an inner corner | He goes on into the wall: only the edge's ends are looked for | 5.6 expects "enters the wall" (also in GPL-162) | **Have:** same |
| Hop to a ledge above | Jump or stick up only climbs up; no room means he stays | 5.11, a ledge 1.8 higher, expects "hangs below" | **Make** `hop_up`. Until then the end of `ledge_grab` |
| Hop beside | Stops at the gap or at a change of level over 0.05 | 5.8 (0.10 higher), 5.9 (gap of 0.5): stays | **Have, unused:** `braced_hop_right` (1.2 to the side, 1.67 s, to be played faster). Left: bake it mirrored with `ClipMirror` |
| Jump back | Ledge: stick back lets go at 0.5 m/s. Wall, ladder: crouch lets go, jump does nothing. Pole: jump leaps off, 4 m/s out and 3.5 up | Only the pole: 6.15, 6.16 | **Make** `jump_back` (push off, half turn). Until then the jump's pose while the body turns |
| Climb sideways | The stick's sideways part is not read | No station | **Make** `wall_side`, one way, the other mirrored. Until then `wall_up`, its hands and feet on the wall by `LimbGrip` |
| Get down onto a ledge, ladder or wall | Nothing looks down. He walks off and falls | 6.11, from the top of a ladder, expects "falls" | **Make** `get_down` (half turn, kneel, lower). Until then `climb_up` played backward |
| Step off a pole's top | The pole ends under his hands: he holds still | 6.12 to 6.14 expect "holds"; no station with a deck | **Have:** `step_up`, short |
| Step off the bars' end | The next hand finds no bar: he stops until crouch or jump. A gap of 0.2 stops him too | 7.7, 7.8 expect "hangs"; line B needs a press | **Have:** a let-go and the jump's landing |

The human found no more clips online, so "make" means our own keys in Python, as for the skater (`tools/scripts/skate_clips*.py`).
Those scripts place feet on a spot and mirror well, but aim arms only by direction. Hands that hold an edge need an arm solver
like the one for legs: that is the first part of task 7. The bones are the same for James and Jimbo.

## 2. Which input starts it

The stick decides where he goes, jump is "leap", crouch is "down". Nothing changes for the moves of today except where marked.

| Holding | Stick | Alone | With jump | With crouch |
|---|---|---|---|---|
| Ledge | To the wall | Climb up (today) | **Hop up** if a ledge is in reach above, else climb up | Drop (today) |
| Ledge | Sideways | Shimmy; **goes round corners by itself** | **Hop beside** if there is an edge, else nothing | Drop |
| Ledge | Away | Drop (today) | **Jump back** | Drop |
| Ledge | Released | Hang | As "to the wall" | Drop |
| Wall, ladder | Up, down | Climb (today) | **Jump back**, as on a pole today | Let go (today) |
| Wall | Sideways | **Climb sideways** | Jump back | Let go |
| Pole | Up, at the top | **Step onto a deck in front**, else hold | Leap (today) | Slide (today) |
| Bars | Along, at the end | **Step off onto a floor**, else hold | Let go (today) | Let go (today) |
| On foot, back to or facing an edge | Any, at a walk or standing | Walks off (today) | Jump (today) | **Get down** onto what is under the edge |

Three rules make this work:

- **Stick back, then jump, must still jump back.** Stick back drops him at once, but his hands hold for another 0.5 s in the drop
  clip. A jump in that time becomes the jump back. Without this, only players who press jump first would get it.
- **A corner keeps its direction.** Round an outer corner the same stick points away from the new wall and would drop him. So the
  shimmy remembers "to the left" or "to the right" until the stick is let go or turned by more than 60°.
- **Get down asks for a hold.** Crouch does it only within 0.6 of an edge with a ledge, ladder or climbing wall under it and a drop
  of at least 1.8, and below 3 m/s. Anywhere else crouch stays crouch, and at a run it stays a slide.

## 3. How it chains, without a stop

| Move | From | Into | How long he is held |
|---|---|---|---|
| Corner | Shimmy | Shimmy at the same speed | About 0.5 s on an arc, at shimmy pace |
| Hop up, beside | Hang, shimmy, a hop before it; a jump pressed in the last 0.3 s counts (`PressMemory`) | Hang; climb up at once if the stick is up | 0.35 to 0.5 s |
| Jump back | Hang, drop, wall, ladder | In the air, facing away: catches a ledge, bar, pole or side wall, or lands and runs on | 0.2 s, then free |
| Climb sideways | Wall climb | Wall climb; drop | Not at all, at the clip's pace |
| Get down | Walk, stand, crouch | Hang, ladder or wall climb; stick down goes on down | 0.8 s |
| Off a pole, off the bars | Climb; bars | On foot at 2.4 m/s, or running on with the stick pushed (`EarlyExit`) | 0.35 s; none |

**One thing blocks chains today:** for 0.5 s after any move *nothing* can be caught (`regrabDelay`). At a jump back of 4 m/s he
passes 2 m in that time, so a wall close behind him cannot be caught. The delay must hold only for the object he left. This also
helps going from one swing to the next.

All moves start with `Approach` and are carried by `HoldCarrier`, so they work on moving objects (`TraversalMovingHoldTest` gets a
case for each).

## 4. Physics queries

Only `raycast`, `shapeCast` and `overlap` of `ScenePhysicsQueries`, which Bullet and Jolt both have. No new query is needed. Rays must
start outside a solid: what a ray does that starts inside one can differ, so each planner is tested on both.

| Move | Looks for |
|---|---|
| Outer corner | Past the edge's end: a ray back at the side face 0.1 under the top, then `edgeAt` along the new edge for 0.5; `overlap` of the body at the new hang |
| Inner corner | A ray along the edge, in front of the face, from the hands: the wall across it; then the top of that wall within 0.05, same `overlap` |
| Hop up, beside | Up: rays down just behind the face from 2.0 above the edge. Beside: `edgeAt` in steps of 0.05 up to 1.5 past the end, 0.3 up or down. Then room for the body (`overlap`) and a free way (`shapeCast`) |
| Jump back | `shapeCast` of the body 0.6 away from the wall; blocked means no jump, and the reason in `lastRefusal` |
| Climb sideways | `wallAt` at both hands and feet one step to the side; a wall that turns by less than 20° is followed |
| Get down | A ray down 0.6 ahead (no floor), a ray back at the face under the edge, `LedgePlanner.grab`'s checks, or a `ClimbableComponent` on the face |
| Pole top, bars' end | A ray down 0.6 to 1.2 ahead: floor within 0.3 over and 0.6 under the feet, room to stand. Bars: first the next bar up to 0.6 ahead |

## 5. Proof

For every task, on Bullet and Jolt:

- **Rules:** the planner over the fake box world (`BoxWorld`): takes it, refuses it at the limit, and the input table above.
- **Course:** its station in `ParkourLab*` expects the good result, so `ParkourLabRowsTest` plays it with a tester's keys.
- **Flow:** a run in `ParkourFlowCourses` with the targets of ANI-90: a hand or foot jumps at most 15 cm a frame, a fade turns at most 20°, the body's
  step changes by at most 10 cm, the camera moves at most 0.3 a frame. Hands within 3 cm of the edge while they hold.
- **Strip:** one row of 8 pictures on Jimbo in `docs/testing/<task>/strips.jpg`, with steps for the human.

## 6. Tasks, in this order

The files named without a folder are in `engine/gameplay/traversal`. Each also touches its station file, `ParkourFlowCourses`
and a test note.

| # | Owner | Task | Files | Do | Done when |
|---|---|---|---|---|---|
| 1 | GPL | Jump back | New `TraversalLedgeMoves.kt` (the hang moves there out of `TraversalStep`), `TraversalClimbMoves`, `PressMemory`, `TraversalComponent` | Ledge, wall, ladder; jump during the drop; the catch delay only for the object he left. 4 m/s out, 3.5 up, in the tuning | From a ledge, wall and ladder he catches a ledge 2 behind him and lands on a deck 3 behind; stick back alone still drops |
| 2 | GPL | Corners | `Ledge`, `TraversalLedgeMoves`, `HoldCarrier` | Outer and inner, 60 to 120°; the direction is kept | 5.5 and 5.6 go round both ways with the stick held still, hands on the edge; takes 5.6 out of GPL-162 |
| 3 | GPL | Off the bars and the pole | `Overhead`, `TraversalAirMoves`, `TraversalClimbMoves`, `Climb` | Step off at the end; cross gaps up to 0.6; step onto a deck at a pole's top | 7.7 and 7.8 cross; line B needs no press at the bars' end; a 3 m pole to a deck 1 away; over a pit he holds on |
| 4 | GPL | Hops | `Ledge`, `TraversalLedgeMoves`, `TraversalRefusals` | Up to 1.8 above, up to 1.5 beside | 5.8, 5.9 and 5.11 reach the other ledge; two hops in a row without a stop; with no ledge in reach jump climbs up as today |
| 5 | GPL | Get down | New `GetDown.kt`, `TraversalStep`, `LocomotionStep` (crouch used up) | Onto a ledge, ladder, climbing wall | 6.11 climbs down; from a 2.2 and a 3 m wall he hangs; crouch in the open and slides are unchanged |
| 6 | GPL | Climb sideways | `Climb`, `TraversalClimbMoves` | Sideways and diagonal at 0.6 m/s, stops at the wall's ends | Across a 4 m wide wall both ways, then onto its top; a hand or foot that holds stays within 3 cm |
| 7 | ANI | Arm solver and `jump_back` | New `tools/scripts/parkour_clips.py`, `skate_clips_rig.py`, `MixamoParkourClips` | Hands on a given edge; the first clip, with marks | Hands within 1 cm of the edge; replaces task 1's stand-in |
| 8 | ANI | Hop clips | The same script, `MixamoParkourClips` | `hop_up`; `braced_hop_right` cut to 0.5 s, its mirror | The flow targets of section 5 for task 4 |
| 9 | ANI | `get_down` clips | The same script | To a hang and to a ladder | The flow targets for task 5; feet no deeper than 3 cm in the wall |
| 10 | ANI | `wall_side` clip | The same script | A loop, mirrored for the other way | Feet and hands slide at most 3 cm; replaces task 6's stand-in |

**Why this order:** the jump back joins every wall, ledge and ladder to all other moves, and its catch delay helps them all.
Corners and bar ends are places where he stops for no visible reason today. Hops, getting down and sideways add new ways.

**In parallel:**

- ANI 7 can start now, beside GPL 1. Then 8, 9 and 10 in any order, at any time: a clip only replaces a name in `animations`.
- GPL 1, 2, 4 and 5 share the ledge files: one agent, one after the other.
- GPL 3, then 6, use other files and can go to a second agent once 1 is in. All add a line to `TraversalStep` and `TraversalComponent`, so
  expect small conflicts.
- **Samples** adds the missing stations first, expecting today's result like the others (small, beside GPL 1): jump back at 2 and 3, a
  climbing wall 4 wide, a pole with a deck at its top, a wall to get down. Otherwise each task brings its own.
- **GPL-162** keeps leaning walls, swings and bars caught as a ledge. It edits `Overhead` and `Climb` too: not beside 3 or 6.

All wait for SMP-94 to land, as the stations are not on `landing` yet.

## 7. Questions for the human

1. **What does jump do on a wall or ladder?**
   - **Leap back off it, whatever the stick does (recommended).** The same as on a pole today, and one rule to remember.
   - Only with the stick back. Safer, but jump then does nothing most of the time.
2. **How does he get down an edge?**
   - **Crouch near it, at a walk (recommended).** Walking off still falls, so a player is never caught by surprise.
   - By himself whenever he walks slowly over an edge. One press less, but it stops players who just want to walk off.
3. **How high may he hop from a hang?**
   - **1.8 (recommended).** Farther than a real climber, but 5.11 then works and the course can have longer walls.
   - 1.2: more believable; 5.11 stays out of reach.
