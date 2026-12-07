# REN-62 — Trails in save games (`SKTR` section): how to test

Trails pressed into a terrain (REN-61) are now saved with the game, in a `SKTR` section of the save file next to the
terrain's scatter state (`SKSD`), and come back when the save is loaded.

There is nothing to check by hand yet. Nothing presses trails until GPL-49, and saving and loading a running game
from the pause menu or a script is not wired into Play (`GameSaves`, AST-60). Check the automated tests:

`.\gradlew.bat :test --tests "com.pafoid.skate.engine.terrain.surface.TrailStateServiceTest"`

- **Byte for byte.** A store with ruts on sand and snow, footprints and a body imprint, partly faded, is saved,
  loaded into an empty store and saved again: the two files are identical. The loaded trails keep fading exactly as
  the saved ones would have.
- **Through a save slot.** A wheel rut pressed into a terrain is saved to a slot with `GameSaves` and loaded into a
  fresh run of the same scene: the same trails, texel for texel. Loading before the terrain is built (as the loading
  screen does, before the spawn prefetch) keeps them through the first build.
- **Edge cases.** A save with no trail section (older saves) loads with no trails. A save made before a patch changed
  the terrain's ground loads without trails, because they would no longer fit the ground. The deformation field
  refills from the loaded trails.

Surfaces are saved by name, so adding or reordering surfaces in a later version never turns saved sand trails into
snow.
