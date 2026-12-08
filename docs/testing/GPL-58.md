# GPL-58: the controls config picker offers only character configs

The **Controls Path** field of the **Skate Trick Input** component used to list every data file of the project
(trick lists, CSV tables, other JSON). It now lists only character configs (`*.character.json`), using the file-name
filter ECS-39 added to asset fields.

## Steps

1. Open a project that has at least one `*.character.json` and another data file (for example a `.json` or `.csv`)
   under `Assets/`.
2. Select the skater (or any object with a **Skate Trick Input** component) and open the picker of **Controls Path**.
   - Expected: only `*.character.json` files are offered, including the engine's `skater.character.json`. The other
     data files are not.
3. Pick one.
   - Expected: the field shows it.

Headless test: `SkateTrickInputControlsPickerTest`.
