# ANI-85: traversal moves play once (slice a)

## What changed

- In a parkour move the body moves the runner and the clip only poses him. Before, the clip's own movement was added to
  the body's: he flew over the vault box, the step and the edges.
- The clip keeps the pace of the move. When he holds still on the climbing wall or the ladder, he is still. Climbing
  down the ladder plays the climb backward.
- On the climbing wall and the ladder, each hand and foot holds its place until it reaches for the next one.
- **Not done yet (slice b):** the vault still shows its run-up instead of the vault, the ledge grab shows only its
  start, and the climb onto a ledge is very fast (its whole 3.9 s clip in 0.7 s).

## Steps

Create a new project from the **Parkour** template and press **Play**. Press **H** to hide the instructions.

1. **Step up** (the low grey step after the stairs): walk into it with **W**.
   - Expected: he steps onto it and stands on it. He does not float in front of it, then jump back.
2. **Wall run** (red wall): run at it with **Shift** + **W** and press **Space** 1 to 3 m before it.
   - Expected: he runs up the wall and climbs onto its top, close to the wall and the edge all the way.
3. **Climbing wall** (brown): press **Space** at it, hold **W** for a second, then let go of every key.
   - Expected: he stops and stays still, with his hands on the wall.
4. Hold **S** for half a second, let go, then hold **W** to the top.
   - Expected: he climbs down, stops, stays still, then climbs on and gets onto the top. While he climbs, a hand stays
     in place until it reaches up.
5. **Ladder** (yellow): the same as steps 3 and 4. Walk into it with **W**, no **Space**.
   - Expected: the same. Climbing down looks like climbing up played backward.
6. **Ledge** (blue wall): press **Space** at it to grab, shimmy with **A** and **D**, then **Space** to climb up.
   - Expected: he hangs with both hands on the edge. His hops sideways keep pace with his movement. After the climb he
     stands on the top, not above it.

## Before and after

Top rows before, bottom rows after, at the same frames of the same input. The number is the frame, 60 a second.

| Move | Shots |
|---|---|
| Climbing wall: up, holding (99 to 220), down, holding (380, 410), top | [wall](ANI-85/wall.jpg) |
| Ladder: up, holding (115 to 160), down, holding (360, 380), top | [ladder](ANI-85/ladder.jpg) |
| Ledge: grab, hang, shimmy (120 to 165), climb up (215 on) | [ledge](ANI-85/ledge.jpg) |
| Step up | [step](ANI-85/step.jpg) |
| Wall run | [wall run](ANI-85/wallrun.jpg) |
| Vault, running | [vault](ANI-85/vault.jpg) |
| Vault, from a walk | [vault from a walk](ANI-85/vaultwalk.jpg) |
| Swing bar | [swing](ANI-85/swing.jpg) |

They are rendered frame by frame with `build.sh scenario` (`expect.images`) instead of a window recording as the design
note planned: the recording has 6 frames a second, and a running vault lasts 0.23 s.

## Automated

- `ParkourClimbPoseTest`, the real scene: holding still on the wall and the ladder, after climbing up and down, hips and
  hands stay within 5 cm; on the wall a hand holds its place along the wall while the body climbs (its distance off the
  wall is not checked: it comes up to 12 cm away from it while he sways to the other side); in the vault, step up, wall
  run and climb up the hips stay within 5 cm of the body, and do not jump after the move.
- `TraversalPoseTest`: the clip's time in each move, and a hand that holds, reaches on and holds again.
- `PinRootSystemTest`: a timed clip through the fade to the next one, and in the skater's controller.

## Not run by the agent

- A gamepad. The Feature Showcase Walker and the skater's climb out of the water were not seen in a picture.
