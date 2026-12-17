# GPL-29: swimming, end to end (slices g1–g6, a1–a3)

The skater now swims. In a **new project** from the Skate game template, MainScene has a **swim basin** off the
south edge of the park, west of the bowl: 10 × 10 m, 3.2 m deep, its water 0.4 m under the floor. Its north side is a
coping level with the floor (climb out there); a ramp along its east side wades out back onto the floor.

What the skater does (Player Controller › Water Response is now **Swim** by default; **Bail** is still a choice):

- **Riding into deep water** throws him off the board; the board floats where it fell.
- **Swimming:** treads at the surface, swims on it, dives (crouch, or look down while swimming), swims under water where
  the camera looks, rises with jump. Sprint is faster.
- **Breath:** a blue **Breath** bar under the combo line drains while the head is under, turns red below 30 % and
  refills at the surface. Running out bails and respawns him at the spawn point.
- **Recall:** R (gamepad Y) puts the board in his hand, in or out of the water.
- **Getting out:** a jump at the surface facing the coping (or any basin wall) climbs out onto it; in open water, or
  facing a wall too high, it only hops. Swimming up the ramp, he walks out once only waist deep.
- **Diving in:** running fast off the floor into the basin dives in head first.
- **Camera:** it never sits half in the water, frames the swimmer lower and looks further up and down under water.
- **Hints:** the bottom hint line names the swim controls at the surface and under water (keyboard or gamepad, as
  used), on foot and riding as before.

Known limits: the climb out plays no climb animation on the skater yet (his controller has no climb-up state: the
body climbs while the pose stays in the swim clip); the Feature Showcase's own basin is TLG-54.

## Steps

1. Create a **new** project from the Skate game template and open **MainScene**.
   - Expected: south of the park, west of the bowl, a concrete basin filled with calm water (object **Swim basin**,
     with **Swim basin_Coping**, **Swim basin_Ramp** and the walls).
2. Select **Skater**: **Player Controller › Water Response** reads **Swim**; it has a **Swim** component (Body
   Height 1.82, Body Radius 0.25) and a **Traversal (Parkour)** component with only **Climb Out of Water** ticked.
3. Press **Play**. Get on the board (**E**), turn toward the basin and push into it.
   - Expected: he falls off as the board reaches the water; the board floats; he swims (if he went under, hold
     **Space** to come up). The hint line reads "W A S D swim · Shift faster · Space climb out at an edge (or hop) ·
     Ctrl dive · R recall the board".
4. Swim around with **W A S D**, then press **Ctrl**.
   - Expected: he dives head first and swims under water where the camera looks. The hint reads "... swim where you
     look · ... Space rise · Ctrl sink ...". The **Breath** bar appears and drains. The camera is clearly under the
     surface, never half out.
5. Hold **Space** to come up.
   - Expected: he treads at the surface; the bar refills and disappears.
6. Dive again and stay under until the bar empties.
   - Expected: it turns red below 30 %; at empty he bails and respawns at the spawn point.
7. Go back into the water (walk in off the floor's edge), swim away from the board and press **R**.
   - Expected: a puff where the board was and in his hand; he swims holding it.
8. Swim to the north coping, face it and press **Space**.
   - Expected: he climbs out and stands on the floor, the board still in hand.
9. Jump back in. Press **Space** in open water, away from the walls.
   - Expected: only a small hop. (Every basin wall is as high as the coping, so a jump facing any of them climbs out.)
   Then swim to the ramp along the east side and swim up it.
   - Expected: about waist deep he stands up and walks out onto the floor, once (no flickering between swimming and
     walking).
10. Run (**Shift**) off the floor's edge into the basin and jump at the edge.
    - Expected: a splash and a head-first dive forward, ending under water.
11. Stop Play. Set **Water Response** to **Bail**, Play and walk into the basin.
    - Expected: he bails and respawns, as before GPL-29.
12. Switch the game language to French: the swim hints and the "Souffle" label are in French.

## Headless checks

- The Skate template's `Scenarios/swim.scenario.json` (`skate test <project>`, SMP-16): on the real MainScene the
  skater rides off the floor into the basin, treads, recalls the board, swims back to the coping and climbs out; he
  ends on the floor north of the coping with the board in his hand.
- `SwimSystemTest`, `SwimBreathTest`: diving and surfacing publish once (`SwimDived`, `SwimSurfaced`), the breath drains
  under water and refills, with its `BreathChanged` events.
- `SkaterSwimDefaultsTest`: the skater swims by default, sized to the model, with climb-out only and the swim and
  climb-up clips; the basin's depth, coping height within the climb-out reach, position at the floor's edge and the
  ramp from the bottom to the coping's top under 25°.
- `ControlHintsTest`, `SkateHudSystemTest`: the swim and underwater hints in every scheme, on each device, EN/FR.
- `SwimEntryExitTest`: a rider falls off over water deep enough to swim in, not over a shallow one or high above it.
- Slice tests: GPL-67 to GPL-71 (`docs/testing/GPL-67.md` … `GPL-71.md`), ANI-52 to ANI-55.
