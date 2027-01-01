---
name: skate-physics
description: "Physics: rigid bodies, colliders, collision layers, joints, vehicles and wheels, fracture, cloth, raycasts from scripts and tuning. Use for rigid bodies, colliders, joints, vehicles, fracture and physics settings. Not for scene layout (skate-scenes) or script logic beyond physics calls (skate-scripting)."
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
| `Kinematic` | a script setting its `linearVelocity` and `angularVelocity` | moving platforms, lifts, doors |

- `entity.createPrimitive` (skate-scenes) already makes a primitive solid: a collider that fits its mesh and a
  `Static` Rigid Body (`--body DYNAMIC`, `KINEMATIC` or `NONE` for collider only). Tune those; do not add more.
- Colliders: `BoxCollider3D`, `CapsuleCollider3D`, `CylinderCollider3D` for simple shapes (fast, stable);
  `MeshCollider3D` for static level meshes; `CompoundHullCollider3D` or `CustomCollider3D` for convex props.
  A collider's size is in the entity's local space and **scales with the Transform**.
- Walking characters use a `CharacterBody3D` (a capsule with slopes and steps) instead of a Rigid Body. A platform
  that moves or turns takes them along, and a jump keeps its speed: their `linearVelocity` is relative to it.
- Tune a body with `mass` (kg), `friction`, `restitution` (bounce), `linearDamping`, `angularDamping`,
  `gravityScale`, and `useCCD` for small fast bodies that would pass through thin walls.

## Collision layers

`collisionLayer` (the one layer a body is on) and `collisionMask` (the layers it hits) are bit masks: layer 0 is
`1`, layer 1 is `2`, layer 2 is `4`. Two bodies collide only when each one's mask holds a layer of the other.
Name the layers and set which pairs collide for the whole project with `project.setCollisionLayers`; the table
is `{"names": [...], "rows": [...]}`, where `rows[i]` is the mask of layers that layer `i` collides with.

## Triggers and contacts in scripts

A Rigid Body with `isTrigger` true detects overlaps without pushing anything, for engine systems (pickups,
water, interactions). Scripts do not receive collision or trigger callbacks: they ask.

- `ctx.physics.overlapBox(center, halfExtents)`: the entities whose colliders touch a box, nearest first (triggers
  and terrain are left out). Use it for "is the player on the goal pad" or "is anything under me" (grounded).
- `ctx.physics.raycastHit(from, to)`: the first hit along a segment: `entity` (a ragdoll bone gives its character),
  `point`, `normal`, `distance`. `ctx.physics.raycast` returns only the distance. For line of sight, aiming, ground.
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
gearbox; the defaults drive a car of half extents 0.9 x 0.3 x 2 m). The wheels are rays from the chassis, not
bodies: `VehicleComponent.wheels` holds each one's mount `offset` (chassis space, metres; the defaults are
±0.8, -0.3, ±1.2, front pair steering, rear pair driven), `radius` (0.35) and suspension (0.3 to 0.5 m long).
A visible wheel is a child entity with a `VehicleWheelComponent` naming its index; Play moves it, so it needs no
position and **no collider**. Keep the chassis root unscaled: its children would stretch with it.
A `VehicleDriveComponent` on the same entity adds driver assists (speed-sensitive steering, traction control, ABS, drift
help, air control); scripts set the same inputs. `handBrake` with `steering` starts a drift, throttle and steering hold it. Traction control and ABS need `longitudinalFriction` to start at y 1.1, as the `CAR` preset sets it. A `TyreEffectsComponent` there adds tyre marks and smoke over its slip limits.

`car.jsonl` (repeat the last five lines for `Wheel_1` to `Wheel_3`; the car drives with or without them):

```
{"op": "entity.create", "args": {"scene": "MainScene", "name": "Car", "position": "0,1.2,-20"}}
{"op": "component.add", "args": {"scene": "MainScene", "entity": "Car", "type": "BoxCollider3D"}}
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Car", "component": "BoxCollider3D", "fields": {"halfExtents": {"x": 0.9, "y": 0.3, "z": 2}}}}
{"op": "component.add", "args": {"scene": "MainScene", "entity": "Car", "type": "RigidBody3D"}}
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Car", "component": "RigidBody3D", "fields": {"mass": 1500, "friction": 0.5, "angularDamping": 0.1, "centerOfMass": {"x": 0, "y": -0.5, "z": 0}}}}
{"op": "component.add", "args": {"scene": "MainScene", "entity": "Car", "type": "VehicleComponent"}}
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Car", "component": "VehicleComponent", "fields": {"maxPitchRollAngle": 0.6}}}
{"op": "entity.createPrimitive", "args": {"scene": "MainScene", "type": "CYLINDER", "name": "Wheel_0", "halfExtents": "0.35,0.1,0.35", "body": "NONE"}}
{"op": "component.remove", "args": {"scene": "MainScene", "entity": "Wheel_0", "component": "CylinderCollider3D"}}
{"op": "entity.reparent", "args": {"scene": "MainScene", "entity": "Wheel_0", "parent": "Car"}}
{"op": "component.add", "args": {"scene": "MainScene", "entity": "Car/Wheel_0", "type": "VehicleWheelComponent"}}
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Car/Wheel_0", "component": "VehicleWheelComponent", "fields": {"wheel": 0, "restRotation": {"x": 0, "y": 0, "z": 90}}}}
```

- `restRotation` 0,0,90 lays the engine cylinder (modelled standing on Y) on its axle. `RigidBody3D.centerOfMass`
  (metres from the body's origin) keeps the car on its wheels: at 0 it tips over in a fast corner, so lower `y` until
  it slides instead. `maxPitchRollAngle` (radians; π is off) also holds it up, past 35° here.
- `airDrag` (N per (m/s)², a road car 0.4) limits the top speed, `downforce` (a race car 2 to 5) adds grip at speed.
  `surfaceGrip` (off by default): tyres follow the ground material's surface; grass and gravel slide and slow the car.
- Presets: `skate op physics.applyVehiclePreset . --scene MainScene --entity Car --preset KART` (`CAR`, `KART`,
  `SLED` on runners) sets wheels fitted to the collider, engine, gears, air drag, centre of mass and the body mass
  (`--mass`, `--keepMass`). After a collider resize, `physics.fitWheels` lays the wheels out again, settings kept.
- A script drives it every frame through `getComponent(ScriptVehicle::class)`: `throttle` (-1 to 1), `steering`,
  `brake`, `handBrake`; it reads `speed`, `rpm`, `gear` (0 neutral, -1 reverse). `skate sample racing` has a tuned car.
- The computer drives a car with a `VehicleDriverComponent` (`skill` 0 to 1, `driving`) along the nearest
  `DrivingPathComponent`, or the one its `drivingPath` names: an entity whose children, in order, are the points of the road's
  middle line (`loop`, `halfWidth`). It brakes for bends, follows or passes other cars, and gets itself back on the road
  when stuck. Put points in every bend, and the first one on the start line. From a script: `ScriptVehicleDriver`.
  `path.create` makes the path with all its points in one call; `path.addPoint` adds one after the point it names:

```jsonl
{"op": "path.create", "args": {"scene": "MainScene", "name": "Road", "points": "20,0,0;0,0,-30;-20,0,0;0,0,30", "halfWidth": 4}}
{"op": "path.addPoint", "args": {"scene": "MainScene", "entity": "Road/Point_00"}}
```

Without `surfaceGrip`, wheels on a terrain take its surface's friction and rolling resistance (splat layer, snow cover,
water) on Bullet (the default backend), so a car slips on ice and drags in mud; Jolt's native car uses a fixed 0.6. On
other ground (a ramp or track built from colliders) they take the Rigid Body's `friction`; with no Rigid Body, 0.5.

A sled or skis: set `"runner": true` on each wheel, with `radius` 0.1, `suspensionMinLength` 0.05 and
`suspensionMaxLength` 0.2. Runners never spin and ignore `throttle`, `brake` and `handBrake`: they slide with the
ground's friction along their length (snow 0.12, ice 0.03; on a collider track, set its body's `friction` to those)
and grip sideways with `lateralFriction` times it (raise that curve for edged skis). A runner slides downhill only when
the slope's tangent is above that friction (0.15 needs about 9°). Push and steer it from a script with forces.

## Cloth

A jacket, cape or skirt is an equipment item: `equip.cloth` in its `.item.json`, on a model skinned to the wearer's bones. A flag, banner or curtain without a model is a `ClothComponent` on an entity (`component.add`): a sheet pinned along the entity's top edge, drawn in plain white. A `RenderComponent` without a model on the same entity gives it a `material`; rotate the entity 90° on Z to pin it to an upright pole. `skate op cloth.applyPreset . --item Assets/Items/coat.item.json --preset JACKET` (`SHIRT`, `CAPE`, `SKIRT`, `FLAG`; or `--scene`, `--entity`) is the start, then `cloth.inspect` with the same target lists its `problems` (no vertices below the cut, missing bones, too many bones for phones). Tune `drag`, `windScale` and `mass` for the wind, `maxDistanceBottom` for how far the hem may move, `damping` to calm it.

## Player character

A walking player is an entity with a `CharacterBody3D`, not a Rigid Body: a capsule that stays upright, walks
up steps (`stepHeight`) and slopes (`maxSlopeAngle`) and slides down steeper ones. Its Transform is the feet. Do
not build a player from a Dynamic Rigid Body held up by `angularDamping` or a script that resets its rotation.

```
{"op": "entity.create", "args": {"scene": "MainScene", "name": "Player", "position": "0,0,-6"}}
{"op": "component.add", "args": {"scene": "MainScene", "entity": "Player", "type": "CharacterBody3D"}}
```

Its look is a child (a model, or a `CYLINDER` primitive with `--body NONE` and its collider removed, as the wheel
above). A script on it moves it through `ScriptRigidBody` (it works on a character body too), in `onFixedUpdate`;
the simulation adds gravity to the vertical speed (`game.move_z` is an axis like `game.move_x`, `skate-project`):

```kotlin
// @param speed: Float = 5.0
onFixedUpdate { ctx, dt ->
    val body = ctx.entity.getComponent(ScriptRigidBody::class) ?: return@onFixedUpdate
    val speed = ctx.properties["speed"]?.toFloatOrNull() ?: 5f
    val v = body.linearVelocity
    v.x = ctx.input.action("game.move_x") * speed
    v.z = ctx.input.action("game.move_z") * speed
    if (ctx.input.isActionDown("game.jump") && kotlin.math.abs(v.y) < 0.01f) v.y = 5f // on the ground
    body.linearVelocity = v
}
```

## Fracture

`fracture.generate` cuts a closed model into pieces (`<model>_fractured.obj` and its `.skfracture`);
`fracture.create` does the same for a model already split into parts. The `.skfracture` file is what a
`DestructibleComponent` uses to shatter. Add one to a solid prop (here the crate of `skate-operations`):

```
{"op": "component.add", "args": {"scene": "MainScene", "entity": "Crate", "type": "DestructibleComponent"}}
{"op": "component.set", "args": {"scene": "MainScene", "entity": "Crate", "component": "DestructibleComponent", "fields": {"mode": "SHATTER", "integrity": 40, "surface": "wood"}}}
```

`mode` is `REMOVE`, `SWAP` (with `brokenPrefab`) or `SHATTER`; with no `fracture` asset, Shatter cuts pieces at runtime.

A script hears each break once, with who broke it: `ctx.events.on("physics.fractured")` (see `skate-scripting`).

## Common mistakes

- Objects tunnel through thin walls: turn on `useCCD`, thicken the wall, or raise `project.setPhysicsRate`.
- Stacks jitter: raise `project.setSolverIterations`, lower `restitution`.
- A body falls through the floor: the floor has a mesh but no collider, or no Rigid Body (`Static`).
- Wrong scale: 1 unit is 1 metre. A giant crate looks right from far away but seems to fall in slow motion.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
