---
name: skate-scenes
description: "Scenes and what is in them: entities, transforms, hierarchy, components, prefabs and overrides, lights, environment, terrain, water, materials, post-processing and navigation. Use for building or changing scenes, entities, components, prefabs, lights, terrain, water, materials and the navigation bake. Not for scripts (skate-scripting), physics tuning (skate-physics) or game UI (skate-game-ui)."
---

# Skate Scenes

A scene is a tree of entities (game objects). Each entity has a name, a Transform (position, rotation in Euler
degrees, scale) and components: a Mesh Renderer draws it, a collider and a Rigid Body make it solid, a Script runs
game logic, a light lights it. The scene itself carries scene-wide components (Environment, Scene Physics).

Change scenes only through operations (`scene.*`, `entity.*`, `component.*`, `prefab.*`, `material.*`...), never
by editing `.scene` files: operations keep ids, references and defaults right, and each one is one undo step.

## How to address things

- **Scene**: by name, without folder or extension: `--scene MainScene`. `scene.list` lists them.
- **Entity**: by path from the scene root, `Parent/Child`: `--entity Level/Ramp`. `scene.entities` lists every
  path with its component types. Names must be unique among siblings or the path is ambiguous.
  `entity.get` takes the path as `--path`; the edit operations take it as `--entity`.
- **Component**: by type as in the Add Component menu (`BoxCollider3D`, `RigidBody3D`, `PointLightComponent`);
  every type and field is in `references/components.md`.
- **Values**: positions, rotations and scales on `entity.*` options are `x,y,z` strings. Field values in
  `component.set --fields` are JSON exactly as `entity.get` prints them: a vector is `{"x": 0, "y": 1, "z": 0}`,
  an enum is its name (`"Static"`).

## Workflow

1. **Inspect**: `scene.entities` for the tree, `entity.get` for one entity's components and field values.
2. **Change**: create entities, add components, set fields. Prefer several small operations in a `skate batch` file
   (one session, saved once at the end, nothing saved if a line fails).
3. **Check**: `entity.get` the result, then validate and run the scene (`AGENTS.md`, "How to work").

## Worked example: a static ramp, a light and a spawn point

`level.jsonl`:

```
{"op": "entity.create", "args": {"scene": "MainScene", "name": "Level"}}
{"op": "entity.createPrimitive", "args": {"scene": "MainScene", "type": "CUBE", "name": "Ramp", "halfExtents": "2,0.25,4"}}
{"op": "entity.reparent", "args": {"scene": "MainScene", "entity": "Ramp", "parent": "Level"}}
{"op": "entity.transform", "args": {"scene": "MainScene", "entity": "Level/Ramp", "position": "0,0.5,6", "rotation": "-12,0,0"}}
{"op": "component.add", "args": {"scene": "MainScene", "entity": "Level/Ramp", "type": "BoxCollider3D"}}
{"op": "component.add", "args": {"scene": "MainScene", "entity": "Level/Ramp", "type": "RigidBody3D"}}
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Level/Ramp", "component": "RigidBody3D", "fields": {"bodyType": "Static", "friction": 0.8}}}
{"op": "entity.createLight", "args": {"scene": "MainScene", "type": "POINT", "name": "RampLight"}}
{"op": "entity.transform", "args": {"scene": "MainScene", "entity": "RampLight", "position": "0,4,6"}}
{"op": "entity.create", "args": {"scene": "MainScene", "name": "PlayerStart", "position": "0,1,-4"}}
```

```
skate batch . level.jsonl --dry-run     # every line runs, nothing is saved
skate batch . level.jsonl
skate op entity.get . --scene MainScene --path Level/Ramp
```

What to know about these operations:

- `entity.createPrimitive` makes a Transform and a Mesh Renderer only, at `0,1,0`, with `halfExtents` as its
  scale. Add a collider and a Rigid Body yourself for anything solid. The collider's size follows the scale, so a
  default `BoxCollider3D` fits a cube primitive.
- A body that never moves is `Static`; one moved by physics is `Dynamic` (the default); one moved by a script is
  `Kinematic`. Physics details are in `skate-physics`.
- Empty entities (`PlayerStart`) are markers a script finds by name (`ctx.scene.find("PlayerStart")`).

## Prefabs

`prefab.spawn` places one of the engine's built-in prefabs (crate, barrel, bench, ramps, rails, lights, trigger
volume, spawn point...; the list is in `references/operations.md`). An instance keeps a link to its prefab:
fields you change on it are **overrides**, listed in its `PrefabInstance`. `prefab.applyOverrides` writes them
into the prefab file (every instance follows); `prefab.revertOverrides` drops them.

`prefab.spawn` works in the editor only for now: from the command line or MCP it fails ("did not reach scene").
Headless, build the object from a primitive and components instead (worked example above).

## Look: materials, lights, environment

- A primitive's material is the model's own. To recolour one entity, give it an override first, then set values:

  ```
  skate op material.assign . --scene MainScene --entity Level/Ramp --kind override
  skate op material.edit . --scene MainScene --entity Level/Ramp --values '{"baseColor": [0.9, 0.4, 0.1, 1], "roughness": 0.7}'
  ```

  `material.save` writes the override to a `.skmat` file other entities can `link`.
- Lights: `entity.createLight` with `DIRECTIONAL`, `POINT` or `SPOT`, then `entity.transform`, then
  `component.set` on the light component (`PointLightComponent`...) for `color`, `intensity` and fall-off.
- Sun, ambient light and time of day are scene values: `environment.set --property timeOfDay --value 17.5` (hours, 0 to 24).
- Weather (sky colour and fog) comes from a preset: `environment.applyPreset --preset FOGGY` (CLEAR_DAY, CLOUDY, FOGGY, SUNSET, NO_FOG).
- Post-processing: `postprocess.setDefaults` for the project, `postprocess.setScene` for one scene.

## Terrain, water, navigation

- Terrain: create its asset with `terrain.createAsset`, shape it with `terrain.applyPreset` and
  `terrain.stroke`; water with `water.editWaves`. Read the options in `references/operations.md` first: these
  take JSON blocks.
- Characters that walk on their own (AI, nav agents) need a baked floor: add a `NavigationComponent` to an entity,
  then `navigation.bake --scene MainScene`. Bake again after you move level geometry.

## Common mistakes

- Using a path that is not unique (two children called `Cube`): rename first (`entity.rename`).
- Setting a field with a made-up name or shape: copy the field from `entity.get` and change the value only.
- Expecting a primitive to collide: it has no collider until you add one.
- Moving level geometry and forgetting the navigation bake.
- Editing the `.scene` JSON by hand: the editor overwrites it, and ids or references break.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
