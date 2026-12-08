# GPL-67: swimming core (GPL-29 slice g1)

A player character whose **Player Controller › Water Response** is **Swim** and that has a **Swim** component
(Add Component › Gameplay › Swim) now swims once the water reaches its chest (Enter Depth, 60 % of the body by
default):

- **Treading:** it floats with its head just above the waves (Head Above Water). Gravity is off while it swims and comes
  back as soon as it leaves the water.
- **Surface swim:** the stick (WASD) swims relative to the camera, flat on the water. Sprint (Shift / left stick click)
  swims faster.
- **Dive:** crouch (C / B on the gamepad), or look down steeply (past Dive Look Angle, 35°) while swimming forward,
  dives about 1.2 m.
- **Underwater:** the stick swims where the camera looks, up and down included. Jump (Space / A) rises, crouch sinks.
  With no input the swimmer hangs in place (Idle Drift).
- **Surfacing:** rising until the head is out of the water goes back to treading.
- **Flow:** a river's current carries the swimmer (Carried by the Flow).
- Foot IK is off while swimming.

The animation is asked for `swim_tread`, `swim_surface`, `swim_under`, `swim_under_idle` by state, with the
`swimSpeed` (0–1) and `swimPitch` (degrees) parameters. **The swim clips come with ANI's slices (a1, a2):** until
then the character keeps its current clip, so it looks like it walks or idles in the water. Judge the movement, not
the pose. The capsule stays upright. The skater keeps **Bail** by default (it gets Swim in slice g6). The underwater
camera, the breath meter, getting in and out at edges, and the board recall come in later slices (g2–g5).

## Steps

1. Open any project with a walking player character (for example the Feature Showcase sample; take control of a
   walking character with T, or use the template's player). Stop Play mode if it is running.
2. Add a deep water: **GameObject › Water** (or an empty object with a **Water** component). Set Size X and Size Z to
   20, Depth to 4, and place it on flat ground with **Position Y = 2.5**, so its surface is 2.5 m above the ground.
   Remove its waves (or leave the default gentle ones).
3. Select the player character. In **Player Controller**, set **Water Response** to **Swim**. Add a **Swim** component
   (Add Component › Gameplay › Swim). Hover a few of its fields: each has a tooltip (English and French).
4. Press **Play** and walk into the water. The pool has straight walls, so the character enters with its head under.
   - Expected: it stops walking and hangs underwater with no input. Hold **jump**: it rises; once the head breaks the
     surface it floats there, head just above the waves, and stays with no input (treading).
   - Optional, chest-deep entry: set the water's Position Y to 1.5 and walk in again. It treads at once, feet near the
     ground. Set it back to 2.5 for the next steps.
5. Push the stick (or W) and turn the camera.
   - Expected: it swims where the camera faces, staying on the surface, at about walking speed; with Sprint it is
     faster. Looking a little down does not make it dive.
6. Press **crouch** once.
   - Expected: it dives about 1 m under the surface and stays there.
7. Underwater, look down and push forward, then look up and push forward.
   - Expected: it swims down along the view, then up along the view. Hold **jump**: it rises straight up; hold
     **crouch**: it sinks straight down. Release everything: it stays where it is.
8. Rise to the surface (look up and swim, or hold jump).
   - Expected: once the head breaks the surface it treads again.
9. Swim to the edge of the water and walk out of its rectangle.
   - Expected: it stops swimming, drops to the ground and walks normally (gravity is back).
10. Set the water's **Flow Velocity** X to 1 and repeat step 4 without touching the stick.
    - Expected: the current carries it slowly along +X. Untick **Swim › Carried by the Flow**: it stays put.
11. Set **Water Response** back to **Bail** and walk into the water.
    - Expected: the character bails and respawns as before; it does not swim. With **None** the water does nothing.

## Headless checks

- `SwimStepTest` (pure rules): chest-deep entry treads, surface swim is camera-relative, sprint, crouch and
  look-down dives, underwater swim along the camera with pitch, jump and crouch rise and sink, surfacing, the flow,
  exit with hysteresis, not allowed while riding or in a parkour move.
- `SwimSystemTest` (systems with a real `WaterQueries` pool): gravity 0 while swimming and the body's own scale back
  after, foot IK suspended and back, the vertical velocity reaching the body, the animation state and parameters,
  `SWIM`/`BAIL`/`NONE`, a skater in the water swims instead of running its skate state.
