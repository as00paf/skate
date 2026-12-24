# CLI-59: clouds from the CLI and MCP

What reaches the clouds, with no operation of their own:

- Every field of the Cloud Layer: `component.set` without `--entity`. New: `entity.get` without `--path` shows the scene
  root's own components, so the fields can be read back too (before, they could only be written).
- `transitionTo`: it eases during play only, so a script calls it (`ctx.scene.clouds`, SCR-83), and `script.setPath`
  attaches the script. Outside play it changes the clouds at once, which is what `component.set` does.
- The weather presets: `environment.applyPreset` changes the sky and the fog only. EDT-281 adds the clouds to its command.

By hand: in the engine folder run `tools/herdr/build.sh dist`; `skate` below is the `skate.bat` it prints. Use `cmd.exe`.

1. `skate create Sky --template empty --dir C:\tmp`, then `cd C:\tmp\Sky`.
2. `skate op component.add . --scene MainScene --type CloudLayerComponent`
3. `skate op component.set . --scene MainScene --component CloudLayerComponent --fields "{\"coverage\": 0.9}"`
4. `skate op entity.get . --scene MainScene`: the components have `CloudLayerComponent` with `coverage` 0.9, and the
   result lists no entities.

Over MCP the same steps are `component_add`, `component_set` and `entity_get`.

Run by the agent: `CloudOpsTest` sets and reads back every field through the operations, and plays a scene whose script,
attached with the operations, eases the clouds. The steps above were not run by hand.
