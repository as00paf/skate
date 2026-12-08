# PHY-56: explode on break

## In the editor

`DestructionSystem` already runs in Play (ECS-40). A REMOVE or SWAP prop shows the explosion without `DebrisSystem`.

1. Open a scene with a floor. Add a barrel: a cylinder or box model with a `RigidBody3D` (Static), a collider and a
   **Destructible** component: mode Remove, Integrity 50, **Explosion Radius** 4, **Explosion Damage** 200,
   **Explosion Impulse** 300. The three explosion fields sit below Debris Hits Characters. Hover each one: its tooltip
   explains it (French too, when the editor is in French).
2. Around it, place two crates 1 m and 3 m away, each with a `RigidBody3D` (mass 20), a box collider and a Destructible
   (mode Remove, Integrity 100). Place a ball (mass 5, no Destructible) 2 m away.
3. Press Play, select the barrel and click **Break Now** in its inspector. Expected: the barrel disappears. The crate
   1 m away breaks too (it takes 150 damage). The crate 3 m away stays, with Integrity 50 in its inspector. The ball
   is thrown away from where the barrel stood.
4. Stop. Copy the barrel twice, 2 m apart in a row, and set their Integrity to 50 and their radius to 3. Press Play and
   break the first one. Expected: the barrels go off one after another, a frame or two apart.
5. Set Explosion Radius to 0 and break the barrel: it disappears, and nothing around it is damaged or pushed.
6. The Shatter status line in the inspector of a Shatter prop with no fracture asset now says the pieces are cut at
   runtime (it used to say this was not available yet).

## Covered headlessly

`DestructionExplosionTest`:
- an explosive prop's break damages and breaks its neighbour with explosion damage, and pushes a loose body (Bullet,
  Jolt, Simple);
- barrels set each other off in a chain;
- a prop shown broken (`showBroken`), or one with no radius, never explodes.
