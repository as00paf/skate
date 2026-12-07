# AST-41: save-game container with named sections

Engine API only: `SaveGame` (named byte sections), `SaveGameStore` (slots as `<slot>.sksave`, atomic writes) and
`SaveSections` (well-known names) in `com.pafoid.skate.engine.assets.save`. No scene content: nothing in the engine
saves or loads a game yet. The first users are the scatter state (`TerrainStateService`, REN-37) and the trail state
(REN-61); the save and load UI is a game-side follow-up. Those tasks bring the testable demo.

## Format

`SKSV` magic, format version 1, the engine version that wrote it, then the sections sorted by name (name, length,
bytes). Sections are opaque to the container, so a section the reader does not know is kept and written back.
A save from another engine version is refused with `SaveVersionMismatchException` (AST-18 decision 2: no migration).
Binary rather than protobuf: the sections are already opaque bytes, and protobuf is not a dependency yet.

Saves go to `defaultSaveDirectory(gameName)`: `%APPDATA%\<game>\Saves`, else `~/.<game>/saves`. They are never
written into the pack.

Automated: `SaveGameTest` (byte-for-byte round-trip including a real `SKSD` section, unknown sections survive a
load-edit-save, deterministic encoding, version and magic refusal, slots, atomic write, slot-name checks).
