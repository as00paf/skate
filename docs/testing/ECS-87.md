# ECS-87: attackDamage and maxHealth stats

Two more stats the engine reads, as `moveSpeed` and `jumpHeight`: `attackDamage` multiplies the damage of everything a
character attacks or shoots with, `maxHealth` multiplies its Max Health and keeps its share of health.

## Steps

The ready-made demo is the Skills station (GPL-97, slice 97l). Until then, in a project made from the **FPS arena**
template, scene `Arena`:

1. Press **Play** and shoot a blue Shooter with the pistol. Count the hits it takes. Press **Stop**.
2. Select `Player`, **Add Component** > **Stats**, and add the lines `attackDamage=3` and `maxHealth=2`.
3. Press **Play**. Check: in Properties, the player's **Max Health** and **Health** are 200; the Shooter takes a third of
   the hits, rounded up.
4. Press **Stop**. Check: Max Health is 100 again.

## Automated

- `CombatSystemTest`: melee, ranged and area attacks. `WeaponSystemTest`: bullets, projectiles and their splash.
  `ThrowablesTest`: the fire a molotov leaves.
- `HealthSystemTest`: the fraction is kept both ways, a zero stat does not kill, nothing changes without the stat or
  outside Play.
