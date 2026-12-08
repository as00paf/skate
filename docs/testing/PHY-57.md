# PHY-57: scatter colliders from a foliage type; edit-mode queries see terrain colliders

## Waiting on the host wiring

Vegetation rules read their foliage type through `FoliageColliders.source`, which the host sets the way it sets
`CollisionMeshes.source` (the editor from the open project, an exported game from its pack). Until it is set (see the
lead's follow-up task), foliage rules get no colliders. Once it is:

1. Make a `.skfoliage` of kind Mesh with one LOD (a tree model) and its collider set to Capsule, radius 0.3, height 4.
   Make a second one the same, with the collider set to From Model.
2. On a terrain, add two scatter rules pointing at these foliage types, with **Collider** on and a low density.
3. Press Play and walk the character into a tree of each kind. Expected: the capsule tree stops it at a round trunk
   about 0.6 m wide (wider for scaled-up trees). The From Model tree stops it at its trunk, and the character can walk
   under its branches. Grass, and a rule with Collider off, never stop it.
4. Set the first type's collider to None and press Play again: the character walks through those trees.

## Visible now

- In edit mode, physics rays and shape queries (`PhysicsSystem.queries`, used for example by the coming vegetation
  `MESH` placement of REN-38c) now hit terrain ground and scatter colliders on the Bullet backend. Before, they only
  hit them once the world had stepped in Play. There is no editor feature to try this by hand yet; the headless test
  covers it.

## Covered headlessly

- `ScatterCollider3DTest` (Bullet, Jolt, Simple):
  - a vegetation rule takes its foliage type's capsule (standing on the ground, scaled with the item) or the box
    fitted to its first LOD;
  - a None type, the built-in grass, a grass type, and a rule with Collider off get nothing;
  - the rule's own model is ignored;
  - an unreadable type gives no colliders.
- `PhysicsSystemTerrainTest`: in edit mode, raycasts hit a static body, a kinematic body, a scatter collider, the
  terrain ground and a dynamic body at its placed pose. Nothing steps (the dynamic body stays in the air).
