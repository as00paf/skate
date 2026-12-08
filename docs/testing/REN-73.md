# REN-73 — Dust bursts where props break: how to test

When a destructible prop breaks (PHY-29), a short particle burst now plays at the break point, chosen by the prop's
`surface`:

| Surface | Burst |
|---|---|
| wood, plywood | brown splinters that fall |
| stone, concrete, brick, rock, tile, asphalt | grey dust that hangs and spreads |
| glass, ice | bright shards that fall fast |
| metal, coping | short orange sparks |
| dirt, gravel, sand, mud | brown dust |
| anything else | a smaller grey dust |

A shatter into many pieces, or a very hard hit, raises up to about three times as much. At most 24 bursts play at
once, so an explosion through a row of crates shows dust on the first ones. The bursts are runtime-only: they never
appear in the hierarchy and are never saved.

1. In a scene with a floor, add a cube 3 m above it with a Rigid Body (mass 10), a Box Collider and a Destructible
   component. Set the Destructible's Mode to `Remove`, Surface to `wood`, Impact Threshold to `0` and Impact Damage
   Per Ns to `10`. With the default values, a break needs a 350 Ns impact, more than a dropped crate gives.
2. Press Play. The cube falls, breaks on the floor and disappears. A burst of brown splinters appears where it hit
   and fades within about 1.5 s.
3. Stop Play, change the Surface to `glass`, then `stone`, and press Play again each time. You see bright falling shards, then
   a grey cloud that hangs for about 2 s.
4. Stop Play. No `Dust:` objects remain in the hierarchy or the saved scene.

Automated: `.\gradlew.bat :test --tests "com.pafoid.skate.engine.ecs.systems.DestructionDustSystemTest"`
- a crate broken through `DestructionSystem` raises wood dust at the break point, and the burst is recycled once its
  particles have died;
- surfaces map to their presets;
- the cap holds, and leaving Play drops the bursts.
