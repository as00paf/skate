# REN-75: saving keeps scatter items changed while still on screen

Before this, a scatter item recorded what gameplay did to it (moved, component changed, broken in place) only when
its chunk unloaded. A save made while the item was still on screen lost the change. `GameSaves.capture` now records
every spawned scatter item first.

## Steps (in-game save and load)

1. Open a scene with a terrain whose biome has a prefab scatter rule (for example crates, `Prefabs/crate.prefab`,
   with a rigid body so they can be pushed). Press Play.
2. Push one crate a few metres, and stay near it so its chunk stays loaded.
3. Pause and **Save**. Keep playing and push the same crate somewhere else.
4. Pause and **Load**. Expected: the crate is back where it was at step 3's save, not where you pushed it after.
   Every other crate is where placement put it.
5. With a Swap destructible prefab as the scatter rule: break one item (it stays as its broken marker), Save at
   once, Stop, Play, Load. Expected: that item is broken; the others are whole.

## Covered headlessly

- `ScatterItemStateTest`:
  - `ABrokenScatterItemStillOnScreen_IsSavedBroken_AndLoadsBroken`: a Swap destructible scatter item marked broken
    and saved while spawned loads broken in a fresh scene; the others stay whole;
  - `AMovedCrateStillOnScreen_IsSavedWhereItWasLeft`;
  - `CapturingResidentItems_RecordsEachChangeOnce_AndAThrownCrateStaysTracked`: a crate thrown into another chunk is
    recorded `MOVED_OUT` plus a foreign item and stays spawned; a second capture records nothing; a later change
    records again; destroying it clears the foreign item;
  - `AStoppedSystem_NoLongerCapturesForItsTerrain`.
