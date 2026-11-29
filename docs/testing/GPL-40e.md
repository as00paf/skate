# GPL-40e: skater state as components (human test)

The skater's riding logic moved from `SkateBehavior` to components and systems. Nothing should feel different.

**Use a new project** (or delete and respawn the Skater): a MainScene saved before this change has no skate
components, so its skater only walks.

## MainScene (skate)

1. Press Play. Walk to the board and press the mount key: the skater steps on, the camera pulls back.
2. Push, ride, brake, steer, ollie, and land: same states and feel as before.
3. Do a kickflip (any control scheme from the pause menu), a grind on the ledge, a manual: the HUD names the trick
   and the combo, the hints follow the scheme, the manual meter shows.
4. Land sideways or too hard: the skater bails, the combo shows as lost, then gets back up.
5. Ride into the pool: bail, then respawn at the spawn point.
6. Dismount and walk: same walk as before.

## Inspector

1. Select the Skater. New components: **SkateStateComponent**, **SkateComboComponent**, **SkateTrickInputComponent**.
2. While playing, SkateStateComponent's **Runtime** section shows the state, time in state, speed, air time, trick, fakie and
   the manual balance live.
3. While playing, change a tuning value, for example **Push → Max Speed** to 2: the skater pushes slower at once.
   Stop: the runtime values reset. A value changed while stopped is saved with the scene.
4. SkateTrickInputComponent → **Control Scheme**: type `thps` (or `ea_skate`, `session`, `skater_xl`): this skater uses that scheme
   whatever the pause menu says. Empty goes back to the pause menu's choice.
5. Save and reload the scene: the three components and their values come back.

Known gap: the skate components are not in the **Add Component** menu yet (they come with the Skater prefab).
