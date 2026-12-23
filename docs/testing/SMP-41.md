# SMP-41: Marble Run visual improvements

Marble Run is now a stone causeway over a turquoise sea. The course, the physics, the rules and the controls are the
same as before.

## Setup

Create a new project from the **Marble Run** template (an older project keeps its old scene), or run
`skate sample marble-run --dir C:\temp\smp41` and open that project. Open the scene `MarbleRun` and press **Play**.

W A S D or the arrows roll, Space jumps, R restarts from level 1, H hides the How to play panel.

## Steps

1. Press Play and do not move.
   - Expected: a pale stone path with navy borders, on piers standing in the sea. Columns on both sides, a red and
     white lighthouse ahead. Teal arrows point along the path. The texts at the top left are on a dark panel.
2. Hold **W**.
   - Expected: the marble's orange and cream swirls turn as it rolls. The camera follows from behind and above, and the
     path ahead stays in view.
3. Roll through the first gem.
   - Expected: a spinning cut gem; it disappears with a small blue burst and *Gems* goes to 1.
4. Jump the first gap with **Space**, just before the edge.
   - Expected: both edges of the gap have a gold strip. A small puff of dust when you jump and when you land.
5. Cross the second gap, go up the ramp and look at the goal.
   - Expected: a gold and cream arch over a yellow target, with golden sparks rising from it.
6. Roll onto the target.
   - Expected: a gold burst, and *Level 1 complete!* on a dark strip. Level 2 starts after 2 seconds.
7. Level 2: stay clear of the two red spike plates (first left, then right), then wait at the crusher.
   - Expected: the crusher is a red bar with cream stripes, going up and down between navy posts. Touching spikes or the
     bar costs a life and puts you back at the start.
8. Level 3: jump the three stones, then pass the red striped block.
   - Expected: each stone is a solid pillar in the sea. The block slides along the dark line in the floor.
9. Reach the third goal.
   - Expected: *YOU WIN!* with the time, the gems and *Press R to play again*, all on one dark panel.
10. Press **R**, then roll off the side.
    - Expected: the marble drops to the water, *Lives* goes to 2 and it is back at the start. It never floats.

Look for: anything you can see through, a floor that flickers, a trap or an edge that is hard to see, stutter.

## Frame time

Exported game in a 1920 x 1080 window, vsync off, Intel Arc Pro B390 (integrated), the same 12 views, runs before
and after in turn. Other builds were running on the machine.

| | Median | 95th percentile |
|---|---|---|
| Before (3 runs) | 1.7 to 2.5 ms | 2.9 to 3.4 ms |
| After (3 runs) | 5.3, 5.3 and 8.1 ms | 7.3, 7.3 and 11.2 ms |

At 60 frames per second a frame may take 16.7 ms. Six later runs of the same scene had medians of 5.0 to 5.8 ms, so the
8.1 ms run was most likely slowed by the other builds.

What the new look costs (median of three runs each, everything on: 5.4 ms):

| Turned off | Median | Saves |
|---|---|---|
| The sea (`Sea`) | 3.0 ms | 2.4 ms |
| The sun's shadows (`Cast Shadows` on `Sun`) | 4.0 ms | 1.4 ms |
| Reflections in the water (`ssrEnabled` 0 in `Assets/Materials/lagoon.skmat`) | 4.3 ms | 1.1 ms |
| Columns and lighthouses | 5.2 ms | 0.2 ms, within the noise |

The sea costs the most. Turning its reflections off is the cheap setting: it gives back about a third of the added time
and loses the columns' reflections. A coarser sea mesh (`quadSize` 2) saves nothing sure on its own (4.9 to 5.6 ms); with
the reflections off as well it gives 4.0 to 4.2 ms. No single setting gives most of the time back without removing the
sea. The template keeps them all on.

## Automated

- `MarbleRunSceneryTest`: every model and texture the scene names is generated; only the floors, the ramps and the
  marble collide; each drawn slab is as large as its collider; every pier reaches the sea bed; the scenery stays clear
  of the course.
- `MarbleRunPlayTest`: the bot still wins the three levels with 9 gems and no life lost.
