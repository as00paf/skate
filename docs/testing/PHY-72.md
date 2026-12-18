# PHY-72: wheels take terrain surface friction; runner wheels for sleds

## What changed

- `RaycastVehicleSolver` (Bullet, Simple, and Jolt vehicles that have a runner): a wheel on terrain takes the
  friction and rolling resistance of the surface under it (`IPhysics3D.contactSurfaces`, the same lookup bodies use:
  splat layer, snow cover, water). On a body it takes that body's `friction`, as before.
  - Tyres: grip = sqrt(curve × surface friction) (Jolt's combine, unchanged); the surface's rolling resistance slows
    the chassis as it slows bodies (`RollingDrag`).
  - Runners (`WheelConfig.runner = true`): never spin, are never driven or braked, no rolling resistance; slide with
    the surface's Coulomb friction along their length and grip sideways with `lateralFriction` × surface friction.
- Jolt: vehicles with any runner wheel run on the solver; car vehicles stay native and take the terrain body's fixed
  friction (0.6), not the splat.

## Automated

`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.physics3d.VehicleSurfaceFrictionTest" --tests "com.pafoid.skate.engine.physics3d.RaycastVehicleTest"`

On Bullet, Jolt and Simple: a sled glides > 9 m on snow and less than 1/2.5 of that on sand; pushed sideways it keeps
> 3 m/s on ice and over 1.5× what it keeps on snow; throttle and brakes do nothing on runners; a braking car stops more
than twice as far on ice as on park concrete; a rolling car keeps most of its speed on concrete and loses it on sand.

## By hand (editor)

The inspector has no Runner checkbox yet (requested from skate-editor); set it through the CLI or MCP:

1. Open a project with a terrain that has a snow layer or snow cover (Feature Showcase's terrain, or paint one).
2. Add a sled: an entity with a Dynamic `RigidBody3D` (mass 120), a `BoxCollider3D` (half extents 0.5, 0.15, 1) and a
   `VehicleComponent`, placed just above the terrain on a slope.
3. `entity.get` the sled, set `"runner": true` on each entry of `VehicleComponent.wheels` (and smaller wheels:
   `radius` 0.1, `suspensionMinLength` 0.05, `suspensionMaxLength` 0.2), send the list back with `component.set`.
4. Play: the sled slides down a snowy slope and keeps sliding on the flat; on an ice layer it slides sideways more
   easily when it turns. Throttle does not move it.

Not run by the agent: the by-hand editor steps (no inspector field yet).
