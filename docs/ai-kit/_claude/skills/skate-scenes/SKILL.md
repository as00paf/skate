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
  `entity.get` takes the path as `--path`; the edit operations take it as `--entity`. Leave it out for the scene root's
  own components (environment, clouds).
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
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Level/Ramp", "component": "RigidBody3D", "fields": {"friction": 0.8}}}
{"op": "prefab.spawn", "args": {"scene": "MainScene", "prefab": "RAIL", "position": {"x": 3, "y": 0, "z": 2}}}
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

- `entity.createPrimitive` makes a solid object at `0,1,0`, with `halfExtents` as its scale: a Mesh Renderer, a
  collider that fits the mesh (box for a cube or plane, capsule for a sphere, cylinder for a cylinder) and a
  `Static` Rigid Body. `--body DYNAMIC` makes it fall and get pushed, `KINEMATIC` lets a script move it, `NONE`
  leaves the collider alone (no body). The collider scales with the Transform, like the mesh.
- A body that never moves is `Static`; one moved by physics is `Dynamic`; one moved by a script is `Kinematic`.
  Physics details are in `skate-physics`.
- `prefab.spawn` places a built-in prefab (the rail here) with its own mesh, colliders and body (next section).
- `entity.reparent` keeps the object where it is in the scene and rewrites its Transform for the new parent
  (`--keepLocal true` keeps the numbers instead). `entity.reorder` puts it `--before` or `--after` another object.
- Empty entities (`PlayerStart`) are markers a script finds by name (`ctx.scene.find("PlayerStart")`).

## Prefabs

`prefab.spawn` places one of the engine's built-in prefabs (crate, barrel, bench, ramps, rails, lights, trigger
volume, spawn point...; the list is in `references/operations.md`), or one of the project's. An instance of a
project prefab keeps a link to its file:
fields you change on it, children and components you add or remove, and the order of its children, are
**overrides**, listed in its `PrefabInstance`; they stay when the prefab changes. `prefab.applyOverrides` writes them
into the prefab file (every instance follows); `prefab.revertOverrides` drops them. Without `--keys` both take every
override but the instance's own name and position.

`prefab.spawn` works the same from the editor, the command line and MCP. `--position` is a vector as a scene file
stores it (`{"x": 3, "y": 0, "z": 2}`); `--material` picks one of the built-in surfaces (`CONCRETE`, `METAL`...).

Your own prefabs: build the entity (and its children) in a scene, then `prefab.create` writes it as a `.prefab` file
under `Assets/` (`--path Assets/Prefabs/Snowball.prefab`). The result's `path` is what a script spawns:
`ctx.scene.spawn("Assets/Prefabs/Snowball.prefab")`. `prefab.spawn --prefab Assets/Prefabs/Snowball.prefab` (or its
id, `Snowball`) places a linked instance in a scene; a project prefab comes before a built-in one of the same name.
`scene.saveAs` writes scenes only, never prefabs.

## Look: materials, lights, environment

- A primitive's material is the model's own. To recolour one entity, give it an override first, then set values:

  ```
  skate op material.assign . --scene MainScene --entity Level/Ramp --kind override
  skate op material.edit . --scene MainScene --entity Level/Ramp --values '{"baseColor": [0.9, 0.4, 0.1, 1], "roughness": 0.7}'
  ```

  `material.save` writes the override to a `.skmat` file other entities can `link`. On a linked entity
  `material.edit` changes that file, so every entity linked to it changes too, and the answer names the `file`. To
  change one entity alone, run `material.assign` with `--kind unlink` first. `component.set` refuses the `material` of
  a linked entity, because the scene saves only the link.
- Lights: `entity.createLight` with `DIRECTIONAL`, `POINT` or `SPOT`, then `entity.transform`, then
  `component.set` on the light component (`PointLightComponent`...) for `color`, `intensity` and fall-off.
- Sun, ambient light and time of day are scene values: `environment.set --property timeOfDay --value 17.5` (hours, 0 to 24).
- Weather (sky colour, fog and, if the scene has a cloud layer, its clouds) comes from a preset: `environment.applyPreset --preset FOGGY` (CLEAR_DAY, CLOUDY, FOGGY, SUNSET, NO_FOG; the last keeps the clouds). The clouds are the scene root's `CloudLayerComponent` (`component.add`, `component.set`, no `--entity`); a script eases them to the same presets with `ctx.scene.clouds` (`skate-scripting`).
- Post-processing: `postprocess.setDefaults` for the project, `postprocess.setScene` for one scene.

## Characters with skills

`component.add` a `StatsComponent` (`stats`: one `name=base:min:max` line each) and a `SkillsComponent` (`slots`:
`action=skill` lines, such as `skill.slot1=dash`) on the character. The engine itself reads the stats `moveSpeed`,
`jumpHeight`, `attackDamage` and `maxHealth` as multipliers: declare them with base 1 (`moveSpeed=1`). Slots work on
the character the player controls. `entity.createUi --kind SKILL_TREE` and `--kind SKILL_BAR` add the skill tree screen
(K, or the left stick button) and the bar with the slots and cooldowns. `skills.define` writes the trees;
`skills.rename` changes a skill's id, also in the characters that have it.

## Terrain, water, navigation

- Terrain: create its asset with `terrain.createAsset`, shape it with `terrain.applyPreset` and
  `terrain.stroke`; water with `water.editWaves`. Read the options in `references/operations.md` first: these
  take JSON blocks.
- A custom terrain shape is a recipe: `component.set` on `TerrainComponent` with `{"recipe": {"steps": [...]}}`
  (noise, domainWarp, falloff, terrace, curve, clamp). Flat pads, ramps and building plots are stamps:
  `terrain.setStamps`. Every step type and stamp field, with defaults, is under `TerrainComponent` in
  `references/components.md`.
- Characters that walk on their own (AI, nav agents) need a baked floor: add a `NavigationComponent` to an entity,
  then `navigation.bake --scene MainScene`. Bake again after you move level geometry.

## Trails in sand and snow

- The ground: a terrain layer whose surface is sand, snow or mud, or a mesh with `receiveTrails` on its
  `RenderComponent` and such a surface in its material. Dirt and gravel take footprints only, no wheel lines.
- The writer: a `TrailWriterComponent` with `wheels` on (skis, runners, wheels) or `feet` on. Set `wheelHeight` to where
  the wheels touch flat ground. On bumps they may dip under the surface or leave it by up to `contactDistance`; raise
  that if a line has gaps. One writer has one or two axles; put more on child entities.
- A line ends when the wheels leave the ground, when the entity is switched off (`active = false`, also for one frame)
  and at a `teleport`, so a respawn draws no line to the new place. An entity that is teleported all the time, such as
  an online player, keeps its line. A script that writes `transform.position` to put an object elsewhere switches it
  off and on again.

## Common mistakes

- Using a path that is not unique (two children called `Cube`): rename first (`entity.rename`).
- Setting a field with a made-up name or shape: copy the field from `entity.get` and change the value only.
- Expecting a primitive to fall: `entity.createPrimitive` makes it `Static` unless you pass `--body DYNAMIC`.
- Adding a second collider to a primitive: it already has one that fits; change its fields instead.
- Moving level geometry and forgetting the navigation bake.
- Editing the `.scene` JSON by hand: the editor overwrites it, and ids or references break.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
