# GPL-52: the board's surface roll and landing sounds

The board now publishes AUD-19's `SurfaceContact` (every physics step while riding) and `SurfaceLanded` (on each
touchdown). MainScene's prefabs carry their surface: the floor is `asphalt`, concrete obstacles `park_concrete`, wooden
ramps `plywood`, rails `metal`. The clips are AUD-19's placeholders, so they tell surfaces apart but do not sound final.

## Steps

1. Open a Skate Game project (`MainScene`), turn your speakers on and press **Play**. Get on the board and push.
   - Expected: a rolling sound plays while you ride on the floor. It gets louder and higher as you go faster, and fades
     when you stop.
2. Ride up the **QuarterPipe** behind the spawn (wood).
   - Expected: the roll changes to a hollower wooden sound on the ramp and back to the floor sound when you leave it.
3. Ride onto the **Street_Stairs5** deck or a bank (concrete).
   - Expected: a smoother concrete roll.
4. Ollie on flat ground.
   - Expected: the roll fades out in the air. On landing a landing sound plays, louder after a bigger drop (ollie off
     the Euro-gap deck).
5. Ollie onto **Street_Rail** to grind it.
   - Expected: a metal landing sound when the board locks on; no rolling sound while grinding.
6. Step off the board (mount toggle) while rolling.
   - Expected: the roll stops at once.
7. Press **Stop**.
   - Expected: every surface sound stops.

The ledge beside the spawn has no material override, so it sounds like plain concrete.
