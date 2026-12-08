# TLG-41: Parkour template

Setup: in the editor, **New Project**, pick the **Parkour** template, any name. The project opens on the `Parkour` scene.

There are no parkour animation clips yet (ANI-33 slice i8): during a vault, grab or climb the body moves along the
move's path while the pose stays the idle, walk or run pose, and the hands and feet do not reach for the edges.

## In the editor

1. Look at the viewport and the Hierarchy.
   - Expected: a long grey floor with, from the near end: two orange boxes across the whole floor, stone stairs up and down, a blue wall, a second blue wall with a dark roof slab above it (open at its right end), and a glowing yellow pad. The Hierarchy lists `Runner`, `Camera`, `CourseController`, `Vault_1`, `Vault_2`, the `Stairs_*` pieces, `Climb_Wall`, `Shimmy_Wall`, `Shimmy_Roof` and `Goal`.
2. Select `Runner`.
   - Expected: it has **Player Controller**, **Locomotion**, **Traversal (Parkour)** (Vault, Auto Vault and Ledges ticked), **Foot IK** and an **Input State** with Source **Local**.

## In Play

3. Press **Play** (the first Play compiles `course.kts`; wait for it).
   - Expected: the camera is behind the runner, looking down the course. Top-left: *Time 0:00.0* and *Best -*; under them *Run to start the clock*; the controls at the bottom.
4. Hold **Shift + W** toward the first box.
   - Expected: the clock starts as soon as the runner leaves the start, and the hint says to run into the boxes. About a metre before each box the runner rises over it and lands beyond it still running.
5. Press **R**, run over the first box, then let go of Shift and walk (W only) into the second box.
   - Expected: at a walk, the runner stops against the box and does not vault. Step back (S), walk in again and press **Space** about an arm's length from the box: it vaults at walking pace.
6. Walk up and down the stairs.
   - Expected: the feet stay on the treads (no foot sinking into a step or floating above it).
7. Walk into the first blue wall until the runner stops against it, then press **Space**.
   - Expected: the runner jumps up and hangs under the edge. Press **W** (or Space): it climbs up and stands on the wall's top. Walk off the far side: it drops to the floor.
8. Walk into the second blue wall (under the roof) and press **Space** to hang. Press **W**.
   - Expected: the runner keeps hanging: the roof leaves no room to stand.
9. Hold **D**.
   - Expected: it shimmies right along the edge and stops at the wall's end. Once past the roof's end (the last 1.5 m, at the right), press **W** or **Space**: it climbs onto the top. Walk off the far side.
10. Walk onto the yellow pad.
    - Expected: *Finished in m:ss.s! R to run again*; the clock stops, and *Best* shows the same time.
11. Press **R**.
    - Expected: the runner is back at the start, *Run to start the clock*, and *Best* keeps the time. Run again: a faster finish replaces *Best*; a slower one does not.
12. Walk off the side of the floor.
    - Expected: the runner falls and, a moment later, is back at the start.
13. While hanging on a wall, press **Left Ctrl** (or S).
    - Expected: the runner lets go and falls to the floor.
14. Stop Play.

## In an export

15. **File > Export Project** (defaults), run the exported game and repeat steps 3, 4, 7, 9 and 10.
    - Expected: the same as in Play.

Automated:

- `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.ParkourTemplateTest"`: the scene's runner and follow camera, a solid course, and the engine's traversal rules over the course's exact boxes (vault both boxes at a run; the stairs are steps; grab and climb the first wall; under the roof the climb is refused, then allowed after shimmying right).
- `tools/herdr/build.sh test --module tools:cli --tests "com.pafoid.skate.cli.ParkourSampleTest"`: `skate sample parkour` validates and runs headless; the course script's clock, goal, best time, R and fall reset. `SampleExportTest` exports it.
