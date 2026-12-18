# SCR-50: review fixes on SCR-44 (mount requests, script particle bursts)

What changed (GPL-100 and REN-123 reviews of SCR-44):

- Mount requests (`ScriptMountRider.mount()` / `dismount()`):
  - `MountSystem` leaves the request to the skate controller only when `SkateIntentSystem` reads that skater this frame
    (`skateControllerReadsIntent`: the skater components, an enabled Player Controller and an enabled skate
    controller). An AI or cutscene skater (Player Controller disabled), a skater whose skate controller is disabled
    and a skater missing its ground state now get on and off through `MountSystem`. Before, `mount()` returned true,
    did nothing and fired later.
  - `mount()` and `dismount()` return false when the MountRider component is disabled.
  - `MountSystem` sets `mounted` only once the mount object is found.
  - `docs/scripting-api.md` says that a script request wins over the player's mount press in the same frame, and that a
    request made while the skater swims is lost.
- Script particle bursts:
  - `ParticleRuntime.reset()` sets the random stream back, so every Play run spawns the same burst (fixed seed and
    seed 0).
  - `ParticleSystem` also resets an emitter with a pending burst when the scene is stopped, so a burst asked in Edit
    mode or after Play ends never spawns in the next run. `isFinished` is false while a burst waits.

## Covered by headless tests (run by the agent)

`ScriptGameplayFacadesTest` (engine-runtime):

- `MountRider_APlayerSkaterMountsThroughItsSkateController_OutOfRange`, `..._AnAiSkaterWithoutAnEnabledPlayerController...`,
  `..._ASkaterWithItsSkateControllerDisabled...`, `..._ASkaterWithoutGroundState...`: a full skater rig and a board
  4 m away run through the real character systems (`CharacterSystemsChain`). `mount()` puts the rider on the board's
  deck after one update and `dismount()` gets it off after the next, in each case.
- `MountRider_RefusesWithoutAMountOrWhenThereIsNothingToDo`: a disabled rider's `mount()` and `dismount()` return
  false and leave no request.
- `MountRider_ARequestWhoseMountIsGoneLeavesTheRiderOnFoot`: the board is removed after `mount()`; `mounted` stays
  false.
- `Particles_TwoPlayRunsSpawnTheSameBurst_WithAFixedSeed` / `..._WithSeedZero`: two Play runs of the particle system
  (random service rewound as Play does) give the same 8 burst particles.
- `Particles_AStoppedEmittersBurstIsDropped_WhenPlayEnds`: a burst asked with the scene stopped is dropped by the
  particle system and does not spawn when Play starts.

## Manual check in the editor (not run by the agent)

1. Follow `docs/testing/SCR-44.md` steps 1 to 5 (Skate project, Ragdoll on `Skater`, `Puff` emitter, `Crash.lua`).
2. Set the `Puff` emitter's **Seed** to 0. Press Play, press **K** once, note the puff's shape, stop Play. Press Play
   and **K** again: the puff looks the same. Repeat with **Seed** 7: again the same puff on both runs.
3. Select `Skater` and untick its **Player Controller**. Press Play, then **K** (`dismount true`, the skater steps off)
   and **L** (`mount true`): the skater is snapped back onto the board at once, not later.
4. Untick the `Skater`'s **Mount Rider** component, press Play, then **K**: the Console shows `dismount false`.
