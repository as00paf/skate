# GPL-49: skater surface response

The skater now reacts to the surface under it (REN-44 §5):

- **Sand** slows the board hard. Below walking speed (1.2 m/s) the skater steps off and walks on. There is no bail
  (human Q7).
- **Snow and ice** are slippery: a hard carve slides, so the board's travel lags where it points. Ice slides most.
- **Snow, sand, grass, mud and carpet** can't be pushed on. The push button does nothing there, and the skater rolls
  on with the speed it has.
- Landings on **sand and snow** are softer: a drop that bails on concrete is ridden away.
- **Walking** in deep snow is slower (about two thirds of the speed).
- On sand and snow the riding skater and its board **sit lower** (sand 4 cm, snow up to 8 cm). The collider does not
  change.

The values are in the skater config's `surfaceResponse` section (`Data/skater.character.json`) and on the Skater's
**Skate State › Surface Response** in the inspector, with EN/FR tooltips. The surfaces' own values (rolling
resistance, grip, pushable, sink depth) are REN-44's surface table.

## Setup: a sand ground under the skater

1. Create a new Skate Game project (MainScene).
2. Create an empty object named `Beach` and add a **Terrain** component. Set its shape preset to **Flat**. Under
   **Layers**, set every layer's **Surface** to **Sand**.
3. Move `Beach` so the terrain covers the ground under the Skater and the Skateboard, slightly above the existing
   ground (Y = 0.05).
4. Press **Play** and select the Skater in the hierarchy.
   - Expected: **Skate State › Surface** (live, read-only) reads `sand`. If it reads `concrete`, the terrain is not
     under the skater: stop, move `Beach`, and try again.

## Steps

1. **Sand slows and steps off.** Get on the board (E) on concrete off the terrain, push to full speed, and roll onto the
   sand without pushing.
   - Expected: the board slows much faster than on concrete. At about walking speed the skater steps off and walks.
     There is no fall and no bail sound.
2. **Standing on sand.** On the sand, stand still and get on the board.
   - Expected: the skater steps back off at once. Sand is below walking speed, so the board can't be ridden from a
     stop there.
3. **Snow: no push, and carving slides.** Stop. Set the layers' Surface to **Snow**, then press Play. Get on the board
   on the snow and hold push.
   - Expected: nothing happens. The skater stays on the board (snow is slow to push on, not to roll on).
   Get off, walk to concrete, push to full speed, ride onto the snow, and carve hard left and right.
   - Expected: the board points into the turn but keeps travelling partly the old way: it slides. On **Ice**, push
     works and the slide is stronger.
4. **Soft landing.** On snow, drop from a height that bails on concrete (about a 4 m drop, for example off a tall box
   placed on the terrain).
   - Expected: the skater lands and rides on. The same drop onto concrete bails.
5. **Walking in snow.** Off the board on snow, walk and run.
   - Expected: about two thirds of the speed on concrete.
6. **Sink.** Ride slowly on snow and look at the wheels from the side.
   - Expected: the board and the skater sit a few centimetres lower than on concrete (wheels in the snow).
7. **Tuning.** Stop, select the Skater, and under **Skate State › Surface Response** untick **Enabled**. Press Play
   and ride onto the sand.
   - Expected: sand rides like concrete (no slowdown, no step-off, push works).

## Not covered here

- Feet do not sink while walking (the board and the riding skater do). Foot IK plants on the collider.
- Crater stamps on landing are the deformation tasks' work (REN-44 trails), not this one.
