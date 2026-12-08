# GPL-61: traversal states for the Mixamo clips: step-up, wall climb, ladder, wall run, drop

The **Traversal (Parkour)** component (GPL-55, GPL-56) has five new moves. Each plays its Mixamo clip (ANI-51), and
the body follows that clip's own movement:

- **Step up** (`parkour_step_up`): walk into a step 0.25 to 0.45 m high. The character steps up onto it, then walks
  on. It only happens at a walk: running, or on a flight of stairs, the character walks or runs up as before.
- **Wall climb** (`parkour_wall_up`, `parkour_wall_down`): press **Space** facing a wall that has the new **Climbable
  (wall or ladder)** component, kind **Wall**. Push toward the wall to climb up, pull away to climb down. With no
  input, the character holds on (its climbing clip keeps playing). At the bottom it stands on the ground again. At the
  top it climbs onto the top (`parkour_climb_up`) when there is room to stand. **Left Ctrl** lets go.
- **Ladder** (`parkour_ladder`): the same on a **Climbable** of kind **Ladder**, which you can also start by walking
  into it. Going down plays the same ladder clip: there is no ladder-down clip.
- **Wall run** (`parkour_wall_run_climb`): **run** (Shift) at a ledge 1.4 to 2.2 m high and press **Space** 1.2 to
  3 m before it. The character runs up the wall and ends standing on its top. Closer than that, or at a walk, Space grabs
  the ledge as before (GPL-56).
- **Drop** (`parkour_ledge_drop`): letting go of a ledge (Left Ctrl, or pulling away) now plays the drop clip until
  the hands leave, then the character falls.
- **Shimmying left** now plays `parkour_shimmy_left` (right still plays `parkour_shimmy_right`).

The clips' warp windows fit each move to the obstacle: the step-up's `top` window lands the feet on the step, and the
wall run's `ledge` and `top` windows fit the clip's hands to the edge and its feet to the top.

The inspector has new toggles (**Step Up**, **Wall Run**, **Climb**), a **Climbing** tuning section and **Live State ›
Last Climb Refusal**, all with EN/FR tooltips. **Animations** lists the new states and the variants SHIMMY_LEFT and
WALL_CLIMB_DOWN. **Live State › Move** shows the variant while it plays.

**FeatureShowcase** has a climbing course in the Animation area, 2 m in front of the Walker toward +Z (toward the
overview camera). All three pieces face the Walker:

- **[Animation] Step (walk into it: step up)**: a grey step, 0.35 m high, straight ahead of the Walker.
- **[Animation] Climbing wall (jump at it: climb up, down, onto the top)**: a brown wall, 3.2 m high, 1.8 m from the
  step toward +X, in the same row. It has a Climbable component (Wall).
- **[Animation] Ladder (walk into it: climb)**: a yellow ladder up the front of **[Animation] Ladder platform**, a
  2.6 m grey block, past the wall toward +X. It has a Climbable component (Ladder).

The wall to run up is the GPL-56 ledge wall, 0.9 m from the Walker toward -X.

## Steps (Feature Showcase)

1. Open **FeatureShowcase** and go to the **Animation** area (Focus button). Find the course: the step, the climbing
   wall and the ladder in a row, on the side of the Walker toward the overview camera.
   - Expected: select the climbing wall: it has **Climbable (wall or ladder)**, Kind **Wall**, with a tooltip. The
     ladder's Kind is **Ladder**.
2. Select **[Gameplay] Walker (engine components only)**.
   - Expected: its **Traversal (Parkour)** component has **Step Up**, **Wall Run** and **Climb** ticked and a
     **Climbing** section, each field with a tooltip. **Animations** lists DROP, STEP_UP, WALL_CLIMB,
     WALL_CLIMB_DOWN, LADDER, WALL_RUN and SHIMMY_LEFT, as well as the first five.
3. Press **Play**, select the Walker, and set its Input State **Source** to **Local**. Turn the view so that the step
   is straight ahead and the Walker is between you and the step. The camera flies with WASD too.
4. **Step up.** Walk (W, no Shift) into the step.
   - Expected: about half a metre before it, the Walker steps up onto it with the step-up clip, in a bit more than a
     second (**Move**: STEP_UP, then NONE). It stands on the step and keeps walking. Walk off the back and do it
     again holding **Shift**: running, it does not play the step-up.
5. **Climb a wall.** Walk to the climbing wall, face it from about half a metre and press **Space**.
   - Expected: the Walker goes onto the wall and holds on (Move: WALL_CLIMB). Hold **W**: it climbs with the
     climbing clip, about half a metre a second. Release: it stays where it is. Hold **S**: it climbs down with the
     climb-down clip (Move: WALL_CLIMB_DOWN) and, at the bottom, stands on the ground (Move: NONE).
6. **Onto the top.** Climb the wall again and keep holding **W**.
   - Expected: when its hands reach the top, it climbs up onto it (Move: CLIMB_UP) and stands on the top, 3.2 m up.
     Walk off the back to come down.
7. **Let go.** Climb a little, then press **Left Ctrl**.
   - Expected: it lets go and falls to the ground, a little away from the wall.
8. **Ladder.** Walk (W) into the ladder, without Space.
   - Expected: it starts climbing as soon as it reaches the ladder (Move: LADDER), with the ladder clip. **S** climbs
     down to the ground. Climb again and hold **W**: at the top it climbs onto the platform.
9. **Wall run.** Go to the ledge wall (0.9 m from the Walker's start toward -X). Stand about 4 m from its face,
   facing it. Hold **Shift + W** to run at it, and press **Space** when you are 1.2 to 2.5 m from it.
   - Expected: it runs up the wall onto its top with the wall-run clip (Move: WALL_RUN, then NONE). At a walk,
     Space by the wall grabs the ledge as in GPL-56.
10. **Drop and shimmy left.** Grab the ledge wall (walk up to it, Space). Hold **A**.
    - Expected: it shimmies left with the left-hop clip (Move: SHIMMY_LEFT). **D** plays the right hop (Move:
      SHIMMY). Press **Left Ctrl**: it plays the drop clip (Move: DROP), lets go and falls.
11. Stop.
    - Expected: everything is back where it started.

## Not covered here

- The skater and MainScene: unchanged.
- The Walker has no IK Setup, so its hands and feet do not reach for the wall. On a character with an IK Setup using
  the PARKOUR preset, the hands and feet go on the wall while climbing, and the hands on the edge in a wall run or a
  drop.
- Projects created before this task keep their Walker without the course (rule 8). Their Traversal component still
  finds the new clips by their default names.
- Vault, grab and climb-up keep their GPL-55/56 paths. Only the new moves follow their clip's root movement.
