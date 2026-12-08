# AST-60: in-game save and load with terrain sections

No scene content yet: this task adds the runtime API (`GameSaves` in `engine/assets/save`) only. Nothing in Play or
an exported game calls it until the pause menu gets Save and Load entries (GUI) and scripts get access to it (SCR);
the human test of TLG-20 slice 3 (break a crate, fly away, save, quit, load) comes with those.

What the API does, checked headlessly by `GameSavesTest`:

- `GameSaves(SaveGameStore(dir)).save(slot, scene)` writes each terrain's scatter state (`terrain/<id>`) and game clock
  (`terrain-time/<id>`), where `<id>` is the terrain's `.skterrain` GUID, else its seed name.
- `load(slot, scene)` restores them into the running scene: a broken crate stays broken, the respawn clock carries on.
  Loading before a terrain's first build also works.
- Saving over a slot keeps the sections it does not write (other scenes' terrains, game sections).
- `register(SaveParticipant)` adds a game's own sections (`SaveSections.game(name)`).
- An empty slot loads as `false`; another engine version's save throws `SaveVersionMismatchException`.
