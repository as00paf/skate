# TLG-68: Parkour template, bigger arena with one station per parkour move

The Parkour template's course is now 20 m wide and about 150 m long (it was 12 m by 63 m). It has one station for
each parkour move the engine supports, in this order from the start (toward -Z). Each station's name in the Hierarchy
says what to do there, and the hint at the top of the screen changes as you reach it:

| # | Move | Object in the Hierarchy | What it is |
|---|------|-------------------------|------------|
| 1 | Vault | `Vault box (run into it)` | orange box, 1 m high |
| 2 | Stairs (foot IK) | `Stairs (feet on the treads) up 1` … `landing` … `down 1` | stone stairs up and down |
| 3 | Step up | `Step up (walk into it)` | stone step, 0.35 m high |
| 4 | Wall run | `Wall run (run, Space 1.2 to 3 m before it)` | red wall, 2 m high |
| 5 | Ledge grab and climb up | `Ledge (Space at it to grab, W to climb up)` | blue wall, 2 m high |
| 6 | Drop | `Drop (grab, Ctrl to let go)` | green wall, 1.8 m high |
| 7 | Shimmy | `Shimmy wall (grab, D to the open end, climb)` and `Shimmy roof` | blue wall under a dark roof, open at its right end |
| 8 | Wall climb | `Climbing wall (Space at it, W to climb)` | brown wall, 3.2 m high, with a Climbable (Wall) component |
| 9 | Ladder | `Ladder (walk into it)` on `Ladder platform` | yellow ladder, in the middle of a 2.6 m platform, with a Climbable (Ladder) component |
| 10 | Swim: dive in, climb out | `Pool (dive in, swim, Space at the far edge to climb out)` | 12 m pool, 3 m deep, its water 0.3 m below the floor |

Then comes the yellow goal pad.

Every station spans the course, so you have to cross each one. A wall can be crossed with another move that fits it:
the 2 m walls can be grabbed or run up.

The engine has no rope swing, roll or hang-and-hop moves, so the course has no stations for them. The runner has no
parkour or swim animation clips: during a move the body follows the move's built-in path while the pose stays idle,
walking or running. In the pool the runner swims without a swim animation.

## Set-up

1. In the editor, **New Project**, pick the **Parkour** template, any name. The project opens on the `Parkour` scene.

## In the editor

2. Look at the viewport and the Hierarchy.
   - Expected: a long grey floor with the ten stations in the order of the table, a pool across the whole floor near
     the far end, and the yellow goal pad after it. The Hierarchy lists `Runner`, `Camera`, `CourseController`,
     `Goal`, and every object named in the table.
3. Select `Climbing wall (Space at it, W to climb)`, then `Ladder (walk into it)`.
   - Expected: each has a **Climbable (wall or ladder)** component: Kind **Wall** on the climbing wall, **Ladder** on
     the ladder.
4. Select `Runner`.
   - Expected: it has **Player Controller** with **Water Response** set to **Swim**, a **Swim** component,
     **Locomotion**, **Traversal (Parkour)** (Vault, Auto Vault, Ledges, Step Up, Wall Run, Climb and Climb Out of Water of Water
     ticked), **Foot IK**, and an **Input State** with Source **Local**.

## In Play

5. Press **Play** (the first Play compiles `course.kts`; wait for it).
   - Expected: the camera is behind the runner, looking down the course. At the top left: *Time 0:00.0* and
     *Best -*. Under them: *Run to start the clock*. The controls are at the bottom.
6. **Vault.** Hold **Shift + W** toward the orange box.
   - Expected: the clock starts, and the hint reads *Vault: run into the box…*. About a metre before the box, the
     runner goes over it and lands beyond it, still running.
7. **Stairs.** Walk up and down the stairs.
   - Expected: the hint reads *Stairs…*. The feet stay on the treads.
8. **Step up.** Walk (W, no Shift) into the 0.35 m step.
   - Expected: the hint reads *Step up…*. The runner steps up onto the step, then walks on. Walk off the back.
9. **Wall run.** Stand about 5 m from the red wall. Hold **Shift + W**, and press **Space** when you are 1.2 to 3 m
   from the wall.
   - Expected: the hint reads *Wall run…*. The runner runs up the wall and ends standing on its top. Walk off the back.
     (At a walk, Space next to the wall grabs it instead.)
10. **Ledge.** Walk into the first blue wall until the runner stops, then press **Space**.
    - Expected: the hint reads *Ledge…*. The runner jumps up and hangs under the edge. Press **W** (or Space): it
      climbs up and stands on the top. Walk off the back.
11. **Drop.** Walk into the green wall and press **Space** to hang. Press **Left Ctrl** (or S).
    - Expected: the hint reads *Drop…*. The runner lets go and falls back to the floor in front of the wall. Grab
      again and press **W** to climb over it.
12. **Shimmy.** Walk into the second blue wall, under the roof, and press **Space** to hang. Press **W**.
    - Expected: the hint reads *Low roof…*. The runner keeps hanging, because the roof leaves no room to stand. Hold
      **D**: it shimmies right along the edge. Past the roof's end (the last 1.5 m on the right), press **W** or
      **Space**: it climbs onto the top. Walk off the back.
13. **Wall climb.** Face the brown wall from about half a metre away and press **Space**.
    - Expected: the hint reads *Climbing wall…*. The runner goes onto the wall and holds on. Hold **W**: it climbs.
      Release W: it stays where it is. **S** climbs down, and **Left Ctrl** lets go. Climb all the way with **W**:
      at the top it climbs onto the wall, 3.2 m up. Walk off the back.
14. **Ladder.** Walk (W) into the yellow ladder in the middle of the platform, without pressing Space.
    - Expected: the hint reads *Ladder…*. The runner starts climbing as soon as it reaches the ladder. Keep holding
      **W**: at the top it climbs onto the platform. Walk off the back.
15. **Pool.** Hold **Shift + W** toward the pool and press **Space** at its edge.
    - Expected: the hint reads *Pool…*. The runner jumps in. If it is fast enough it dives in head first, with a
      splash. It swims (W A S D). Swim to the far edge, face it and press
      **Space**: it climbs out onto the floor. Swimming in the pool does not reset the run.
16. Walk onto the yellow pad.
    - Expected: *Finished in m:ss.s! R to run again*. The clock stops, and *Best* shows the same time.
17. Press **R**.
    - Expected: the runner is back at the start, the hint reads *Run to start the clock*, and *Best* keeps its time.
18. Walk off the side of the floor.
    - Expected: the runner falls and, a moment later, is back at the start.
19. Stop Play.
    - Expected: everything is back where it started.

## In an export

20. **File > Export Project** (defaults). Run the exported game and repeat steps 6, 10, 13, 15 and 16.
    - Expected: the same as in Play.

## Automated

- `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.ParkourTemplateTest"`. It checks that the scene
  has a swimming runner and one labelled station per move, and that the pool is deep enough to dive into. It then
  runs the engine's traversal rules over the course's exact boxes, so that each station starts its move: vault,
  step up, wall run, ledge grab and climb, drop, shimmy (refused under the roof, allowed at the open end), wall climb
  onto the top, ladder onto the platform, and climbing out of the pool. It also checks that the stairs start no move.
- `tools/herdr/build.sh test --module tools:cli`. Its `ParkourSampleTest` checks that `skate sample parkour`
  validates and runs headless. It also checks the course script's clock, hints (shimmy and pool included), goal,
  best time, R, and the reset after a fall.
