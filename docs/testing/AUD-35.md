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
   stay on the asphalt. `RacingRunoffTest` covers the other surfaces (docs/testing/SMP-53.md).
2. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.systems.AudioVehicleTyresTest" --tests "com.pafoid.skate.engine.audio.TyreAudioTest"`
   Expected: exit 0 (one tyre voice for four wheels, cross-fade by load, skid on locked wheels, silence in the air).

## B. Racing sample, editor Play (speakers or headphones on)

The demo is in the **Racing** template. The coloured patches that lay across the -X straight are gone: the track is all
asphalt, and the other surfaces are in the run-off outside it. docs/testing/SMP-53.md has the map. Only the sound
changes from one surface to another, not the grip.

1. Create a new project from the **Racing** template (New Project wizard, **Racing**), or run
   `skate sample racing --dir <folder>` and open `Racing.skateproject`. Open scene `Racing`.
   - Expected: the Hierarchy lists `Verge_*`, `GravelTrap_*` and `Surface_*` after `Corner_3`.
2. Press **Play** and wait a second at the start line.
   - Expected: silence from the tyres (the car is not moving).
3. Hold **W** up the start straight.
   - Expected: a low road rumble that rises in pitch and volume as the speed goes up. No squeal while driving straight.
4. Before the first corner, press **Space** (hand brake) while still moving fast, and steer.
   - Expected: a rubber squeal on top of the rumble while the car slides. It fades away once the car grips again.
5. Drive over each surface (docs/testing/SMP-53.md says where) at a steady speed.
   - Expected: concrete (a rumble with a knock from the slab joints), dirt (a crackly rumble), gravel
     (dense pebble rattle), grass (a soft swish), sand (a soft hiss), snow (a crunchy squeak), water (a spray hiss).
     The sound changes as the wheels cross onto each surface. For a moment, with the front wheels on one surface and
     the rear wheels on the next, both are heard together.
6. On gravel or dirt, brake hard with **S** or pull the hand brake.
   - Expected: a gritty scrape instead of the rubber squeal you heard on asphalt.
7. On the water patch, pull the hand brake.
   - Expected: a louder spray hiss.
8. Press **Stop**.
   - Expected: every tyre and skid sound stops.

Not run by the agent: listening to the sounds (steps 3 to 7). The agent checked the code paths with the tests in A and
a Play run of the generated sample (window and log, car parked at the start line).
