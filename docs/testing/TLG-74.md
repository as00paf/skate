# TLG-74: key bindings and project actions from the CLI and MCP

A headless session (the CLI's `skate op` / `skate batch` and the MCP server) now runs the engine's input system with
its built-in actions (UI navigation, character movement, jump, sprint, interact, ...), with no window or devices. So
`input.editBindings` and `input.editProjectActions` work outside the editor. Before, both failed with
`Key bindings need the engine's input system, which this session does not run` (EDT-175 test step 8, now fixed).
Nothing changes in the editor.

`skate <args>` means `.\gradlew.bat :tools:cli:run --args="<args>"` from the repository root (see
`docs/testing/TLG-70.md`). Use a scratch folder for `<tmp>`.

## CLI

1. `skate sample --dir <tmp>` creates `<tmp>/FeatureShowcase`.
2. `skate op input.editBindings <tmp>/FeatureShowcase --kind rebind --action jump --index 0 --binding "{\"type\":\"key\",\"key\":298}"`:
   prints `{"changed":true}` and exits 0. The `.skateproject` file now has `"jump"` under the bindings' `overrides`,
   with `{"type":"key","key":298}` (F9) first.
3. `skate op input.editBindings <tmp>/FeatureShowcase --kind reset --action jump`: `{"changed":true}`; `jump` leaves
   `overrides` (back to Space and gamepad A).
4. `skate op input.editBindings <tmp>/FeatureShowcase --kind remove --action jump`: fails with
   `remove requires 'index'` (exit 1); nothing is written.
5. `skate op input.editProjectActions <tmp>/FeatureShowcase --actions "<json>"`, where `<json>` is the content of
   `<tmp>/FeatureShowcase/Assets/Data/input.actions.json` with one more entry in `actions`:
   `{\"id\":\"tools.dash\",\"name\":\"Dash\"}` (escape the quotes as in step 2). It prints `{"changed":true}` and
   `input.actions.json` now has `tools.dash` next to `showcase.ping`.
6. Optional: open `<tmp>/FeatureShowcase` in the editor, then **Window › Key Bindings**: `tools.dash` is listed with
   the project actions.

## MCP

With the MCP server running (`docs/testing/TLG-70.md`): `project_open` on `<tmp>/FeatureShowcase`, then
`input_editBindings` with `{"kind":"rebind","action":"jump","index":0,"binding":{"type":"key","key":298}}` returns
`{"changed":true}`. Then `save` and `project_close`: the `.skateproject` file has the F9 binding for `jump`.
`input_editBindings` with `{"kind":"remove","action":"jump"}` is a tool error (`remove requires 'index'`).
