# TLG-35: the Showcase "Surfaces" area, how to test

The Feature Showcase has a new **Surfaces** area (REN-44 §11 task 11) where you can try the surface work on a board.
It is the new row nearest the overview camera, in front of the Prefabs area. The floor now reaches it. Seen from the
start line (looking down -Z, away from the overview camera), from left to right, it holds:

- **`[Surfaces] Sand pit`**: an 8 x 8 m flat terrain. Every layer's Surface is Sand.
- **`[Surfaces] Ice patch`**: an 8 x 8 m flat terrain. Every layer's Surface is Ice. A translucent pale blue sheet,
  `[Surfaces] Ice sheen`, lies over it to show it is ice. The sheet has no collider.
- **`[Surfaces] Snow slope`**: a 12 x 12 m snow terrain. A 1.2 m ridge crosses it near the start line. The long side
  runs down toward -Z.
- Six 1.5 m lanes, from **`[Surfaces] Lane: concrete`** through `park_concrete`, `plywood`, `brick` and `tile` to
  **`carpet`**. Each lane is a static box whose material names its surface.
- **`[Surfaces] Coping ledge`**: a grindable ledge along the right edge of the park concrete lane.
- **`[Surfaces] Skater`** (the Skater prefab) at the start line, in front of the lanes. **`[Surfaces] Skateboard`**
  lies a metre ahead of it.
- **`[Surfaces] Camera`**: a camera that follows the skater.

Like the Walker in the Animation area, the skater's **Input State** source is **None**, so WASD keeps flying the
showcase camera. You switch the skater to **Local** in Play.

## Setup

1. `.\gradlew.bat run`, then **File > New Project** with the **Feature Showcase** template. An existing showcase
   project does not get the area: create a new one.
2. Open the `FeatureShowcase` scene.
   - Expected: the overview shows the whole floor, now longer toward the camera. The Surfaces row is nearest the
     camera: two flat patches (yellow sand, pale blue ice), a white snow hump, then six coloured lanes.
3. In the overlay legend (top left), the last button reads **Surfaces: nearest row (sand, ice, snow slope, skate
   surfaces; a board to ride)**.
   - Expected: the legend still ends above the minimap (bottom left), with no overlap.

## Steps

1. **Surfaces debug view.** Select `[Surfaces] Sand pit`. In its Terrain component, under **Tools**, tick **Show
   Surfaces**.
   - Expected, left to right: sand **yellow**, ice **light cyan** (under the sheet), snow **white**. Then the lanes:
     concrete **grey**, park concrete **pale grey**, plywood **tan**, brick **red**, tile **lilac** and carpet
     **pink-red**. The coping ledge is **orange**. Untick it when you are done.
2. **Get the skater.** Press **Play**. Select `[Surfaces] Skater` and, in **Input State**, set **Source** to
   **Local**. Press **C** twice: the view cycles Camera, then `[Camera] FirstPerson`, then `[Surfaces] Camera`,
   which is behind the skater.
   - Expected: **Skate State › Surface** (live) reads `concrete`.
3. **Mount and ride the lanes.** Walk (W) to the board and press **E** to get on. Push (**Left Shift**) and ride
   straight down each lane in turn. Steer with A/D. Watch **Skate State › Surface**.
   - Expected: it reads `concrete`, `park_concrete`, `plywood`, `brick`, `tile`, then `carpet`, as you ride onto
     each one. The roll sound changes with the lane: plywood is hollow, and brick and tile clack.
   - Expected on **carpet**: push does nothing. The board rolls on with the speed it has and slows quickly.
4. **Coping.** Ollie (Space) onto the coping ledge along the park concrete lane and grind it.
   - Expected: Surface reads `coping` while you grind. The grind's slide sound rings like metal.
5. **Sand.** Push to full speed on concrete and roll straight into the sand pit without pushing.
   - Expected: Surface reads `sand`. The board slows much faster than on concrete. At about walking speed the skater
     steps off and walks on, with no fall and no bail. On the sand, standing still, get on the board (E): the skater
     steps back off at once.
6. **Ice.** Ride onto the ice patch at speed and carve hard left and right.
   - Expected: Surface reads `ice`. The board slides: it points into the turn but keeps travelling partly the old
     way. Push still works on ice.
7. **Snow slope.** Walk from the start line up onto the snow ridge. Then get on the board at the top, facing down the
   long side (away from the start line), and ride down without pushing. Carve on the way down.
   - Expected: walking on snow is slower (about two thirds of the speed). Push does nothing on snow. The board rolls
     down the slope on its own and slides when it carves. It sits a few centimetres lower in the snow. Surface reads
     `snow`.
8. **Back to the overview.** Press **C** again.
   - Expected: the showcase camera returns. Set the skater's source back to **None** and press **Stop**.

## Notes

- Trails in the sand and snow come with GPL-50 (stamp writers). Until then the terrains take no ruts.
- The snow slope's sides are open: the terrain ends there, so you can drop off its sides to the floor.
- Footstep sounds need footstep markers on the walk clips. Steps 3 to 7 hear only the board's roll, slide and
  landing sounds.

## Automated

`.\gradlew.bat :test --tests "com.pafoid.skate.game.samples.*"`:

- `FeatureShowcaseSmokeTest.Showcase_Surfaces_EveryGroundResolvesToItsSurface_AndTheSkaterWaitsBesideItsBoard`
  creates a project and loads the saved scene, then plays it with real Bullet. A physics ray down onto each ground
  finds sand, ice (through the sheet), snow and every lane's surface, coping on the ledge and concrete at the start
  line. It also checks that the slope reaches its 1.2 m ridge and runs down to the ground. The skater and board are
  checked too: they rest on the floor within mount range, the mount names the board, and the input waits for Local.
- `FeatureShowcaseSmokeTest.Showcase_Surfaces_TheSkatersProbeReadsEachGround_OnFootAndOnTheBoard` runs the skater's
  own probe (`SkateSurfaceSystem`) on that scene. The probe reads each ground under the feet, and under the board
  once mounted.
- `FeatureShowcaseCameraCycleTest`: C cycles Camera, `[Camera] FirstPerson` and `[Surfaces] Camera`.
- `FeatureShowcaseTest`: every pad is on the floor and the map, and the 19-row legend stays above the minimap at
  1080p.
