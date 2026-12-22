# SMP-53: Racing track surfaces for tyre sounds

The Racing track is now all asphalt, with run-off between it and the walls: dirt, grass and a gravel trap behind the
corner at the end of each long straight. The coloured patches that lay across the back straight are gone. The four
surfaces the run-off does not need (concrete, sand, snow, water) are patches in the grass beside that straight.

Only the sound changes. The car grips the same everywhere: the engine reads grip and drag per surface from terrain, not
from meshes. GPL-102 does the driving feel.

## Setup

Create a new project from the **Racing** template (an older project keeps its old scene), or run
`skate sample racing --dir C:\temp\smp53`. Open the scene `Racing`, turn the sound on and press **Play**.

W / S drive, A / D steer, Space is the hand brake, R restarts. Every corner is a right turn, so the outside of the track
is always on your left.

## Where to hear each surface

| Surface | Object | Where to drive | Tyre sound |
|---|---|---|---|
| Asphalt (dark grey) | `Ground` | the track | low road rumble |
| Dirt (brown) | `Verge_East` | start straight, left edge | crackly rumble |
| Gravel (beige) | `GravelTrap_North` | end of the start straight: go straight on instead of turning | dense pebble rattle |
| Grass (green) | `Verge_West_*` | back straight (after the second corner), left edge | soft swish |
| Concrete (light grey) | `Surface_Concrete` | same edge, first patch | rumble with a knock |
| Sand (yellow) | `Surface_Sand` | same edge, second patch, before the gate | soft hiss |
| Snow (white) | `Surface_Snow` | same edge, third patch, after the gate | crunchy squeak |
| Water (blue) | `Surface_Water` | same edge, fourth patch | spray hiss |

`GravelTrap_South` is the same trap at the end of the back straight. `Verge_North` and `Verge_South` are grass.

## Steps

1. Press Play and hold **W** up the start straight.
   - Expected: only the asphalt rumble, rising with the speed.
2. Do not turn at the end. Brake with **S** as you reach the corner.
   - Expected: the car leaves the asphalt and stops in the beige trap, before the wall. The sound changes to gravel as
     the wheels cross the edge, and braking there scrapes instead of squealing.
3. Press **R**. Steer left onto the brown verge and follow it.
   - Expected: the dirt sound. With two wheels on the asphalt and two on the dirt, both are heard.
4. Turn right at the first two corners onto the back straight, then keep to the left edge, over the patches.
   - Expected: grass between the patches, and each patch has the sound in the table.
   - The gate's posts stand at the edge of the asphalt. Passing outside them misses the gate, and the lap does not
     count until you drive through it.
5. On any surface, pull the hand brake while moving.
   - Expected: that surface's skid sound.
6. Drive three clean laps on the asphalt.
   - Expected: gates, lap count and times work as before.

## Automated

- `RacingRunoffTest` (`com.pafoid.skate.templates`), on Bullet and on Jolt with the real circuit and the shipped sound
  sets on a fake audio device: a car that brakes too late after either long straight, steering or not, stops in gravel
  and is heard on it; on each of the seven run-off surfaces the wheels report that surface, and the tyre and skid loops
  playing are that surface's and no other; the run-off leaves no gap and no overlap.
- `RacingTemplateTest`: the autopilot's lap through the gates, on asphalt only.
- `skate run <project> --scene Racing --frames 480 --dt 0.0166667 --input docs/testing/SMP-53-gravel.jsonl --track Car`
  ends in the gravel trap (z above 56). `SMP-53-verge.jsonl` ends on the dirt verge (x above 26).

The template has no AI cars; the autopilot in `RacingTemplateTest` stands in for one.
