# AUD-41: engine sound of vehicles, and a skid that means something

Every powered car (an object with a **Vehicle** component and a driven wheel) now has an engine sound: it idles when
parked, its pitch follows the engine speed, it is brighter with the throttle open than closed, it thumps on a gear
change and stutters at the red line. It uses at most 3 voices per car. A sled has no engine.

The tyre squeal changed too. It used to play through most of a straight launch. Now it needs a slide of more than
8 degrees, a wheel close to locked, or a real burnout (more than 9 m/s of wheelspin).

The sounds are generated placeholders (`tools/scripts/vehicle_engine_sounds.py`), to be replaced by a recorded pack.

## A. Automated check

`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.audio.VehicleEngine*" --tests "com.pafoid.skate.engine.audio.TyreAudioTest" --tests "com.pafoid.skate.engine.ecs.systems.AudioVehicle*" --tests "com.pafoid.skate.templates.RacingEngineSoundTest"`

Expected: exit 0. `VehicleEngineDriveTest` drives a car on real Bullet and Jolt physics: the pitch rises in each gear
and drops on each upshift, a clean launch has no skid, and a corner skids exactly while a wheel is over 8 degrees.
`RacingEngineSoundTest` does the same on the real Racing scene: idle, revs, gear change, coasting, 1 to 3 engine voices.

## B. Racing template (speakers or headphones on)

1. Create a project from the **Racing** template and open the scene `Racing`. Press **Play** and touch nothing.
   - Expected: a quiet, low idle.
2. Hold **W** along the start straight.
   - Expected: the engine gets louder and higher. When it changes gear there is a soft thump, the pitch falls, then
     climbs again.
   - At full throttle today's car spins a rear wheel at the start, so you still hear squeal for 2 to 3 seconds.
     That is a real burnout: it goes away with traction control (GPL-102 slice b). The end of the straight is quiet.
3. Let go of **W**.
   - Expected: the engine turns softer and duller at once, and its pitch sinks with the speed.
4. Get up to speed and pull the hand brake (**Space**) while going straight.
   - Expected: a squeal while the rear wheels are locked, fading out as the car stops.
5. Drive gently and steer a little: no squeal. Steer hard at speed.
   - Expected: a squeal as the front tyres start to slide. If the car rolls over first, set **Center of Mass** Y of
     `Car` to `-0.5` (Properties, **Rigid Body**), as in docs/testing/PHY-92.md.
6. Press **Stop**: every sound stops at once.

## C. Feature Showcase

1. Open the Feature Showcase, press **Play** and go to the `Vehicle` area.
   - Expected: the blue toy car idles. Hold **I** to drive it: the engine revs up. Walk away: it gets quieter, and is
     silent from 80 m.
