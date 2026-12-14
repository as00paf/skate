# CLI-1: navigation bake from the CLI and MCP

`navigation.bake` bakes a scene's Navigation component(s) without the editor: on a headless session, it builds its own
physics world (no window, no GL), bakes on the scene's colliders, saves the grid to `Scenes/<scene>.nav` (or the
`.nav` the component already names) and sets the component's **Nav Data** with one undoable edit. The editor's
**Bake** button runs the same bakes and sets Nav Data the same way (still in the background, with its progress bar).

`skate <args>` means `.\gradlew.bat :tools:cli:run --args="<args>"` from the repository root (see
`docs/testing/TLG-70.md`). Use a scratch folder for `<tmp>`.

## Setup (editor)

1. `skate sample --dir <tmp>` creates `<tmp>/FeatureShowcase` (scene `FeatureShowcase`, which has no Navigation yet).
2. Open `<tmp>/FeatureShowcase` in the editor. Create an empty object at the root of the scene, name it `Navigation`,
   and add a **Navigation** component to it (default size 40 × 10 × 40 around the object, over the showcase's floor).
3. Save the scene (Ctrl+S) and close the editor.

## CLI

4. `skate ops --area navigation` lists `navigation.bake` with its `--scene` and `--entity` parameters.
5. `skate op navigation.bake <tmp>/FeatureShowcase --scene FeatureShowcase` prints
   `{"baked":[{"entity":"Navigation","file":"Scenes/FeatureShowcase.nav","navData":"<guid>","cells":<n>,"millis":<ms>}]}`
   with `cells` above 0, then `{"saved":...}`, and exits 0. No window opens.
6. `<tmp>/FeatureShowcase/Scenes/FeatureShowcase.nav` exists (with its `.meta`), and `Scenes/FeatureShowcase.scene`
   now has `"navData": "<guid>"` on the Navigation component.
7. `skate op navigation.bake <tmp>/FeatureShowcase --scene FeatureShowcase --entity Nowhere` fails with
   `Entity 'Nowhere' not found in scene 'FeatureShowcase'` (exit 1). `--scene Nope` fails with `Scene 'Nope' not found`.
8. Open the project in the editor again and select `Navigation`: Nav Data shows the baked file, and the navigation
   overlay draws the walkable cells over the floor.

## Editor (same bake path)

9. In the Navigation inspector click **Bake**: the progress bar runs, then `Saved to Scenes/FeatureShowcase.nav (… ms).`
   **Edit › Undo** brings Nav Data back to its previous value, as before CLI-1.

## MCP

With the MCP server running (`docs/testing/TLG-70.md`): `project_open` on `<tmp>/FeatureShowcase`, then
`navigation_bake` with `{"scene":"FeatureShowcase"}` returns the same `baked` JSON as step 5. `undo` clears Nav Data
again (the `.nav` file stays), `redo` sets it back, then `save` and `project_close` write it to the scene.
