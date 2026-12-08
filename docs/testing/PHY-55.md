# PHY-55: broken props in saves, loads and late joins (PHY-29 slice 29i)

## What can be tested in the editor now

Props saved as broken in a scene file are shown broken in Play. This works without `DebrisSystem`, for SWAP and REMOVE:

1. Open a scene. Make a prefab named `broken.prefab`, for example a flattened crate. Add a crate with a `RigidBody3D`
   (Static), a box collider and a **Destructible** component: mode Swap, Broken Prefab `broken.prefab`.
2. In the crate's Destructible inspector, tick **Broken**. Press Play. Expected: the broken prefab stands where the
   crate was, from the first frame. The console shows no break sound or dust event and no warning. Stop: the crate is
   back, with Broken still ticked.
3. Set the mode to Remove, keep Broken ticked and press Play. Expected: the crate is not there. Untick Broken and
   press Play: the crate is there.

## Waiting on other tasks

- **In-game save and load** (the pause menu's Save and Load) needs `DestructionSystem` registered as a save
  participant with `Engine.gameSaves` (ECS). Once it is: break a Swap crate and a Remove crate with **Break Now** in
  Play, hit a third crate once so it is damaged but whole, then Save. Stop, press Play again, and Load. Expected: the
  Swap crate is its broken prefab, the Remove crate is gone, the third crate has the integrity it had when saved,
  and no break sound or dust plays.
- **Shatter remains** after a load need `DebrisSystem` (ECS-41). Then a Shatter crate with an anchored piece in its
  `.skfracture` comes back as its remains only, with no loose pieces.
- **Late joiners** use `DestructionService.showBroken` from NET.

## Covered headlessly

- `DestructionSaveTest`:
  - a GameSaves save and load into a fresh scene keeps a Shatter prop as its marker and remains (no debris), a Swap
    prop as its broken prefab, a Remove prop gone, and the damaged prop's integrity; no `Fractured` events;
  - the save lists only broken and damaged props;
  - a scene loaded with Broken ticked shows Shatter, Swap and Remove props broken;
  - `showBroken` leaves remains without debris or events;
  - `breakNow` reports the given impulse;
  - a marker leaving the scene takes its remains;
  - a scatter Swap item stays as a marker (no `DESTROYED` record) and its swapped-in prefab goes when it streams out;
  - a scatter Remove item records `DESTROYED`;
  - a scatter item respawned with Broken ticked is shown broken.
- `RuntimeBreakTest`:
  - `breakNow` with a server seed cuts the same base for two crates and reports the seed and the impulse;
  - `showBroken` cuts the base again without events or debris;
  - a break that leaves nothing clears the saved cut.
