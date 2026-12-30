# CLI-87: component.set refuses bad numbers inside lists and nested values

In a project whose scene `MainScene` has an entity `Car` with a Vehicle and an entity `Ground` with a Terrain:

1. `skate op component.set . --scene MainScene --entity Car --component VehicleComponent --fields '{"wheels": [{"radius": 0.4}, {"radius": 0}]}'`
   fails with `'wheels[1].radius' of VehicleComponent cannot be 0.0: it must be from 0.05 to 3`, and the scene file is
   unchanged.
2. The same with `'{"wheels": [{"radius": 0.4}, {"radius": 0.5}]}'` works, and the car has two wheels.
3. The same with `--entity Ground --component TerrainComponent --fields '{"recipe": {"steps": [{"type": "noise", "settings": {"octaves": 0}}]}}'`
   fails and names `recipe.steps[0].settings.octaves`. With `"octaves": 3` it works.
4. The MCP tool `component_set` gives the same messages.

Checked by the agent: the operation behind both tools by `ComponentSetRefusalTest`, on a headless project session.
