# AUD-35: vehicle tyre and skid sounds per surface

Branch: `agents/audio`. Every car (an object with a **Vehicle** component) now makes two sounds:

- a **tyre** loop while its wheels roll: louder and higher-pitched as it goes faster;
- a **skid** loop while its tyres slide over the ground: wheelspin, locked brakes, the hand brake, a drift. In a normal
  turn it stays silent.

Both play the set of the surface under the wheels. When the wheels sit on two surfaces (front on asphalt, rear on
gravel), the two sets are mixed by the weight each one carries. A car plays one tyre loop and one skid loop, not one
per wheel. There are placeholder sets for asphalt, concrete, dirt, gravel, grass, sand, snow and water (spray). Other
surfaces (metal, wood, ice, ...) make no tyre sound until a game gives them clips.

The sounds are synthetic placeholders. They tell the surfaces apart but are not final. The engine sound (RPM, gears) is
not part of this task.

## A. Automated check

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.RacingTemplateTest"`
   Expected: exit 0. With an autopilot on real Bullet and Jolt physics, the Racing car drives a lap, and its wheels
   report asphalt and each of the seven surface patches.
2. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.systems.AudioVehicleTyresTest" --tests "com.pafoid.skate.engine.audio.TyreAudioTest"`
   Expected: exit 0 (one tyre voice for four wheels, cross-fade by load, skid on locked wheels, silence in the air).

## B. Racing sample, editor Play (speakers or headphones on)

The demo is in the **Racing** template. Its `Ground` is now asphalt, and the -X straight (the one after the far end
of the circuit, through `Gate_2`) is covered by seven coloured patches, in driving order:
`Surface_Concrete` (light grey), `Surface_Dirt` (brown), `Surface_Gravel` (beige), then past `Gate_2`
`Surface_Grass` (green), `Surface_Sand` (yellow), `Surface_Snow` (white), `Surface_Water` (blue). They have the track's
grip, so the car drives the same on every one of them. Only the sound changes.

1. Create a new project from the **Racing** template (New Project wizard, **Racing**), or run
   `skate sample racing --dir <folder>` and open `Racing.skateproject`. Open scene `Racing`.
   - Expected: the Hierarchy lists `Surface_Concrete` .. `Surface_Water` after `Corner_3`.
2. Press **Play** and wait a second at the start line.
   - Expected: silence from the tyres (the car is not moving).
3. Hold **W** up the start straight.
   - Expected: a low road rumble that rises in pitch and volume as the speed goes up. No squeal while driving straight.
4. Before the first corner, press **Space** (hand brake) while still moving fast, and steer.
   - Expected: a rubber squeal on top of the rumble while the car slides. It fades away once the car grips again.
5. Drive round to the -X straight and keep a steady speed across the patches.
   - Expected, patch by patch: concrete (a rumble with a knock from the slab joints), dirt (a crackly rumble), gravel
     (dense pebble rattle), grass (a soft swish), sand (a soft hiss), snow (a crunchy squeak), water (a spray hiss).
     The sound changes as the wheels cross onto each patch. For a moment, with the front wheels on one patch and the
     rear wheels on the next, both are heard together.
6. On the gravel or dirt patch, brake hard with **S** or pull the hand brake.
   - Expected: a gritty scrape instead of the rubber squeal you heard on asphalt.
7. On the water patch, pull the hand brake.
   - Expected: a louder spray hiss.
8. Press **Stop**.
   - Expected: every tyre and skid sound stops.

Not run by the agent: listening to the sounds (steps 3 to 7). The agent checked the code paths with the tests in A and
a Play run of the generated sample (window and log, car parked at the start line).
