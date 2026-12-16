---
name: skate-physics
description: "Physics: rigid bodies, colliders, collision layers, joints, vehicles and wheels, fracture, raycasts from scripts and tuning. Use for rigid bodies, colliders, joints, vehicles, fracture and physics settings. Not for scene layout (skate-scenes) or script logic beyond physics calls (skate-scripting)."
---

# Skate Physics

Physics runs at a fixed rate (`project.setPhysicsRate`) on the project's backend (`project.setPhysicsBackend`;
Bullet for a new project). An entity takes part when it has a **collider** (its shape) and a **Rigid Body** (how it
moves). Every physics component and field is in `references/components.md`.

## Bodies and colliders

| Body type (`RigidBody3D.bodyType`) | Moves by | Use for |
|---|---|---|
| `Static` | never moves | floors, walls, ramps, level geometry |
| `Dynamic` (default) | forces, gravity and collisions | crates, balls, debris, a rolling player |
| `Kinematic` | a script setting its transform | moving platforms, doors driven by code |

- `entity.createPrimitive` (skate-scenes) already makes a primitive solid: a collider that fits its mesh and a
  `Static` Rigid Body (`--body DYNAMIC`, `KINEMATIC` or `NONE` for collider only). Tune those; do not add more.
- Colliders: `BoxCollider3D`, `CapsuleCollider3D`, `CylinderCollider3D` for simple shapes (fast, stable);
  `MeshCollider3D` for static level meshes; `CompoundHullCollider3D` or `CustomCollider3D` for convex props.
  A collider's size is in the entity's local space and **scales with the Transform**.
- Walking characters use a `CharacterBody3D` (a capsule with slopes and steps) instead of a Rigid Body.
- Tune a body with `mass` (kg), `friction`, `restitution` (bounce), `linearDamping`, `angularDamping`,
  `gravityScale`, and `useCCD` for small fast bodies that would pass through thin walls.

## Collision layers

`collisionLayer` (the layers a body is on) and `collisionMask` (the layers it hits) are bit masks: layer 0 is
`1`, layer 1 is `2`, layer 2 is `4`. Two bodies collide only when each one's mask holds a layer of the other.
Name the layers and set which pairs collide for the whole project with `project.setCollisionLayers`; the table
is `{"names": [...], "rows": [...]}`, where `rows[i]` is the mask of layers that layer `i` collides with.

## Triggers and contacts in scripts

A Rigid Body with `isTrigger` true detects overlaps without pushing anything, for engine systems (pickups,
water, interactions). Scripts do not receive collision or trigger callbacks: they ask.

- `ctx.physics.overlapBox(center, halfExtents)`: the entities whose colliders touch a box, nearest first (triggers
  and terrain are left out). Use it for "is the player on the goal pad" or "is anything under me" (grounded).
- `ctx.physics.raycastHit(from, to)`: the first hit along a segment, with `entity`, `point`, `normal`, `distance`;
  `ctx.physics.raycast` returns only the distance. Use it for line of sight, aiming, ground distance.
- `ctx.physics.gravity`: the world gravity vector.

## Moving bodies from scripts

Get the body with `e.getComponent(ScriptRigidBody::class)`. Set `linearVelocity` or `angularVelocity` (in
`onFixedUpdate`), or `teleport(position, rotation)` to place it, stopped. Never write a Dynamic body's
`transform.position` every frame: the simulation overwrites it and contacts break.

## Worked example: a goal pad and a ball that must reach it

A sphere primitive with `--body DYNAMIC` is a ball that falls and rolls. There is no sphere collider in
`references/components.md` (look a type up, never guess it): the primitive gets a `CapsuleCollider3D` with almost
no straight part (radius 0.7, the engine sphere mesh's radius, scaled with the Transform like the mesh: 0.21 m at
scale 0.3), as in the `marble-run` template. `ball.jsonl`:

```
{"op": "entity.createPrimitive", "args": {"scene": "MainScene", "type": "SPHERE", "name": "Ball", "halfExtents": "0.3,0.3,0.3", "body": "DYNAMIC"}}
{"op": "entity.transform", "args": {"scene": "MainScene", "entity": "Ball", "position": "0,3,0"}}
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Ball", "component": "RigidBody3D", "fields": {"mass": 2, "restitution": 0.4, "useCCD": true}}}
{"op": "entity.create", "args": {"scene": "MainScene", "name": "GoalPad", "position": "0,0,12"}}
```

```
skate batch . ball.jsonl --dry-run
skate batch . ball.jsonl
skate op entity.get . --scene MainScene --path Ball
skate run . --scene MainScene --frames 120 --track Ball   # where the ball ends up after 2 s
```

The goal check, in a script on any entity:

```kotlin
onFixedUpdate { ctx, dt ->
    val pad = ctx.scene.find("GoalPad") ?: return@onFixedUpdate
    val touching = ctx.physics.overlapBox(Vector3f(pad.transform.position).add(Vector3f(0f, 0.5f, 0f)), Vector3f(1f, 0.5f, 1f))
    if (touching.any { it.name == "Ball" }) ctx.events.emit("goal.reached", null)
}
```

## Joints

Add a `JointComponent` to a body, then set it in one step with `physics.editJoint`: `jointType` (`FIXED`,
`HINGE`, `CONE_TWIST`, `SLIDER`, `SIX_DOF`), `connectedBodyGuid` (the other body's id from its `entity.get`; empty
pins it to the world), `anchor` and `axis` in local space, limits in radians:

```
skate op component.add . --scene MainScene --entity Door --type JointComponent
skate op physics.editJoint . --scene MainScene --entity Door --fields '{"jointType": "HINGE", "anchor": {"x": -0.5, "y": 0, "z": 0}, "axis": {"x": 0, "y": 1, "z": 0}, "limitMin": 0, "limitMax": 1.6}'
```

## Vehicles

A car is a Dynamic chassis (Rigid Body, about 1500 kg, a box collider) with a `VehicleComponent` (wheels, engine,
gearbox; the defaults drive a car of half extents 0.9 x 0.3 x 2 m). Each visible wheel is a child entity with a
`VehicleWheelComponent` naming its wheel index. A script drives it every frame through
`getComponent(ScriptVehicle::class)`: `throttle` (-1 to 1), `steering`, `brake`, `handBrake`; it reads `speed`
and each wheel's state. Start from the `racing` template when the game has cars.

## Fracture

`fracture.generate` cuts a closed model into pieces (`<model>_fractured.obj` and its `.skfracture`);
`fracture.create` does the same for a model already split into parts. The `.skfracture` file is what a
`DestructibleComponent` uses to shatter. Add one to a solid prop (here the crate of `skate-operations`) and set
its fields like any component, in a batch file:

```
{"op": "component.add", "args": {"scene": "MainScene", "entity": "Crate", "type": "DestructibleComponent"}}
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Crate", "component": "DestructibleComponent", "fields": {"mode": "SHATTER", "integrity": 40, "surface": "wood"}}}
```

`mode` is `REMOVE`, `SWAP` (with `brokenPrefab`) or `SHATTER`; with no `fracture` asset, Shatter cuts pieces at
runtime. Every field is in `references/components.md`.

## Common mistakes

- Objects tunnel through thin walls: turn on `useCCD`, thicken the wall, or raise `project.setPhysicsRate`.
- Stacks jitter: raise `project.setSolverIterations`, lower `restitution`.
- A body falls through the floor: the floor has a mesh but no collider, or no Rigid Body (`Static`).
- Collider and mesh do not match: remember the collider scales with the Transform.
- Expecting a collision callback in a script: there is none; use `overlapBox` or `raycastHit`.
- Wrong scale: 1 unit is 1 metre. A giant crate looks right from far away but seems to fall in slow motion.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
