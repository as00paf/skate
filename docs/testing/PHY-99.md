# PHY-99: boards and feet stand on ramps, not 4 cm above them

Use a **new** Skate project (File > New Project > Skate). Open `MainScene` and press Play. The start is in the middle of
the hall, facing +Z.

1. **Kicker.** `Flat_Kicker` is the small wooden ramp 12 m to the right (-X), ridden toward +Z. Ride up it and look from
   the side: the wheels touch the wood up to the lip. At the foot of the ramp the board tilts gradually, without a hop.
2. **Bank.** Ride up `Flat_Bank` (17 m to the right) and stop on its top: the wheels touch the deck.
3. **On foot.** Get off and stand on the bank: the soles touch the slope.
4. **Quarter pipe.** Ride up `QuarterPipe` behind the start and roll back: as smooth as before.

In the **Feature Showcase**, break the props of the Destruction area: the pieces fall, pile up and stay on the floor as
before. Falling hull pieces keep their 4 cm padding (without it they drop through floors), so small debris still rests
slightly above the ground.
