# GPL-35: control scheme tuning per project

The trick and flick thresholds of each control scheme (EA Skate, Session, Skater XL, THPS) are in the `controls`
section of the project's skater config, `Assets/Data/skater.character.json`, one block per scheme id. Edit them in
the Properties window like the rest of the skater tuning; they apply the next time you press Play.

New projects get the section with the shipped values. A project created before this change has a copy without it:
the schemes keep their shipped values until the section is added (copy it from the engine's
`assets/Data/skater.character.json`).

## Steps

1. Create a new Skate Game project (MainScene). In the Asset Browser, open `Data` and select
   `skater.character.json`.
   - Expected: the Properties window lists a **controls** section with `ea_skate`, `session`, `skater_xl` and `thps`,
     each with `flick › windowSec`, `endRadius`, `deadZone`, ... and `preload`, `popThreshold`, `popWindowSec`,
     `shoveGraceSec`, `turningDegPerFrame`, `fullTurnDeg`, `directionThreshold`.
2. Under `controls › ea_skate`, set `preload` to **0.95** and click **Apply**.
3. Press **Play**, get on the board (default scheme: EA Skate) and flick a kickflip on the right stick (or IJKL) the
   usual way: pull back about halfway, then flick up-left.
   - Expected: no trick. With 0.95 the stick must be pulled almost all the way back before the flick counts. Pull it
     fully back and flick: the kickflip comes out.
4. Press **Stop**, set `preload` back to **0.6**, Apply, Play again.
   - Expected: the half pull-back flick works again.
5. Select the Skater object in the hierarchy and look at **Skate Trick Input**.
   - Expected: *Controls Tuning* shows `engine:Data/skater.character.json` (the project's copy is used), with an
     EN/FR tooltip.
6. Export the game and run it.
   - Expected: the exported game uses the tuned values (it packs the project's copy of the skater config).
