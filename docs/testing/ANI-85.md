# ANI-85: traversal moves play once

## What changed

- In a parkour move the body moves the runner and the clip only poses him. Before, the clip's own movement was added to
  the body's: he flew over the vault box, the step and the edges.
- The clip keeps the pace of the move, and shows the whole move. Before, a vault showed only its run-up, and a climb onto
  a ledge only its start.
- **Vault:** 0.35 s when he runs (it was 0.23 s). **Climb onto a ledge:** 1.2 s (it was 0.7 s) in Parkour, for the
  Showcase Walker and for the skater's climb out of the water. **Shimmy:** 0.8 m/s in Parkour (it was 1.5 m/s).
- When he holds still on the climbing wall or the ladder, he is still. Climbing down the ladder plays the climb backward.
- On the climbing wall and the ladder, each hand and foot holds its place until it reaches for the next one.
- **Swing bar:** he hangs from the bar with both hands and leans with the swing.
- **Skater:** climbing out of the water shows the climb. Before, he rose in his jump and fall poses.

## Steps

Create a new project from the **Parkour** template and press **Play**. Press **H** to hide the instructions.
An existing project keeps its old durations and its old swing pose.

1. **Vault** (orange box): run at it with **Shift** + **W**.
   - Expected: one hand goes to the box, his legs pass over it, he lands crouched behind it and runs on.
2. **Vault from a walk:** walk at the box with **W** and press **Space** just before it.
   - Expected: the same, slower.
3. **Step up** (the low grey step after the stairs): walk into it with **W**.
   - Expected: he steps onto it and stands on it. He does not float in front of it, then jump back.
4. **Wall run** (red wall): run at it with **Shift** + **W** and press **Space** 1 to 3 m before it.
   - Expected: he runs up the wall and climbs onto its top, close to the wall and the edge all the way.
5. **Ledge** (blue wall): press **Space** at it to grab.
   - Expected: he jumps, reaches up and hangs with both hands on the edge.
6. Shimmy with **A** and **D**.
   - Expected: his hops sideways keep pace with his movement.
7. Press **Space** to climb up.
   - Expected: he pulls himself up, puts a knee on the top and stands up on it. His hands stay by the edge while he pulls.
8. **Climbing wall** (brown): press **Space** at it, hold **W** for a second, then let go of every key.
   - Expected: he stops and stays still, with his hands on the wall.
9. Hold **S** for half a second, let go, then hold **W** to the top.
   - Expected: he climbs down, stops, stays still, then climbs on and gets onto the top. While he climbs, a hand stays
     in place until it reaches up.
10. **Ladder** (yellow): the same as steps 8 and 9. Walk into it with **W**, no **Space**.
    - Expected: the same. Climbing down looks like climbing up played backward.
11. **Swing bar:** run at it and press **Space** to catch it.
    - Expected: he hangs by both hands, and his body leans forward and back with the swing.

Create a new **Feature Showcase** project and press **Play**.

12. **Walker** (Animation area): take control (**T**), run at the orange box, then try the blue ledge wall, the climbing
    wall and the ladder.
    - Expected: the same moves as in Parkour. His hands are less exact: he has no hand targets.
13. **Swim basin:** take control of the Surfaces skater (**T**), get into the basin, swim to its north edge, face it and
    press **Space**.
    - Expected: his hands go to the edge, he pulls himself up, puts a knee on the deck and stands up.

## Before and after

Top rows before, bottom rows after, at the same frames of the same input. The number is the frame, 60 a second.

| Move | Shots |
|---|---|
| Vault, running | [vault](ANI-85/vault.jpg) |
| Vault, from a walk | [vault from a walk](ANI-85/vaultwalk.jpg) |
| Step up | [step](ANI-85/step.jpg) |
| Wall run | [wall run](ANI-85/wallrun.jpg) |
| Ledge: grab, hang, shimmy (120 to 165), climb up (215 on) | [ledge](ANI-85/ledge.jpg) |
| Climbing wall: up, holding (99 to 220), down, holding (380, 410), top | [wall](ANI-85/wall.jpg) |
| Ladder: up, holding (115 to 160), down, holding (360, 380), top | [ladder](ANI-85/ladder.jpg) |
| Swing bar | [swing](ANI-85/swing.jpg) |
| Showcase Walker | [vault](ANI-85/walker-vault.jpg), [ledge](ANI-85/walker-ledge.jpg), [wall](ANI-85/walker-wall.jpg), [ladder](ANI-85/walker-ladder.jpg) |
| Skater climbing out of the water | [skater](ANI-85/skater.jpg) |

They are rendered frame by frame with `build.sh scenario` (`expect.images`). For the Walker's shots the other characters
of the area were taken out, as they stood in front of him.

## Measured

Parkour scene, no window, 60 frames a second, in cm. The table of the design note has the numbers before.

| State | Hips | Hands |
|---|---|---|
| Vault | on the clip's path; no jump at the start or the end | left hand from the box top at the plant: 2 to 10 walking, **20 to 25 running** |
| Step up, wall run | within 8 of the body | no hand targets in the step |
| Grab | within 5 up, 14 forward | about 40 from the edge just before the catch, 0 in the hang two frames later |
| Hang, shimmy | within 2 up, 15 from the wall as posed | 0 in the hang; up to 34 in the middle of a hop, when he lets go |
| Climb up | on the clip's path; no jump at the end | up to 18 from the edge while he pulls himself up (first half) |
| Climbing wall, holding | 0 | 0 |
| Climbing wall, climbing | within 8 up | a planted hand: right 1.9 at most, left **5.3** at most |
| Ladder | within 5; 0 while holding | a planted hand: 3.2 at most |
| Swing | lean with the bar | up to 40 from the bar, mostly under 20 (it was up to 243) |
| Skater, out of the water | on the clip's path | up to 26 from the edge while he pulls himself up |

- **5.3 cm on the climbing wall** is 0.3 over the limit of the design, for three frames: the arm is at its full reach
  (0.49 m) just before the hand lets go.
- **The running vault** has 0.35 s for the whole move, so the hand is on its way over most of it.

## Automated

- `ParkourClimbPoseTest`, the real scene: holding still on the wall and the ladder, hips and hands stay within 5 cm; a
  hand on the wall holds its place while the body climbs; the hips pass over the box and the ledge once, without a jump;
  the hands stay by the edge in the climb and by the bar in the swing.
- `TraversalPoseTest`, `PinRootSystemTest`, `RootMotionTest`: the clip's time in each move, and where the pose stands.
- `TraversalClimbOutTest`: a moved body keeps the speed of its path.
- `SwimSystemTest`, `ClimbOutControllerTest`: the skater keeps the climb until it ends, and ends it standing.

## Not run by the agent

- A gamepad, and a hand-played run in a window.
