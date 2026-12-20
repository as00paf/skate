# GPL-90: Guns and ammo, in the FPS template

Status: **approved** (Q1-Q5 answered as recommended).

## 1. Goal

A game declares weapons as data. An entity wields a weapon, fires it (hitscan or projectile), spends ammo from a magazine
and a reserve, reloads, and picks up weapons and ammo. Damage goes through the existing combat path. The FPS Arena
template uses it, the HUD shows the ammo, the editor edits it, and the Feature Showcase demonstrates it. It follows
the data-asset pattern of achievements, stats, quests and currency (GPL-86 to GPL-89).

## 2. What exists

| Need | Existing piece |
|---|---|
| Ranged attack | `AttackKind.RANGED`, `Combat.damageable`, `Combat.falloff`, `Combat.loudness` (AI hearing), `AttackComponent` |
| Damage and death | `HealthComponent`, `HealthSystem`, `DamageMath`, `DamageTypeSet` |
| Items and pickup | `Inventory`, `ItemDef`, `ItemDatabase`, `InteractionSystem` |
| Raycasts | `IPhysics3D` queries (`PhysicsQueries`) |
| Input | `ActionMap`, `ActionPresets` (`combat` preset) |
| Persistence, events | `GameSaves`/`SaveParticipant`, `EventSystem` |
| Template | `FpsArenaTemplate` |

Missing: weapon definitions, ammo state, reload, projectiles, weapon pickups, a firing system, HUD.

## 3. Design

### 3.1 Definitions (`engine/gameplay/weapons`)
`WeaponSet` is the `.weapons` asset (one per game). `WeaponDefinition`: `id`, `nameKey`, `kind` (`HITSCAN` or
`PROJECTILE`), `damage`, `damageType`, `fireMode` (`SEMI`, `AUTO`, `BURST` with `burstCount`), `roundsPerMinute`,
`pellets` (shotgun, default 1), `spreadDeg`, `range` (hitscan), `falloffStart/End`, `magazineSize`, `ammoType` (an
item id from the `ItemDatabase`), `reloadSeconds`, `reloadMode` (`MAGAZINE` or `PER_ROUND`), `projectile`
(`ProjectileDefinition`: prefab, `speed`, `gravityScale`, `lifetime`, `splashRadius`, `splashDamage`),
`loudness`, `recoil`, `muzzleOffset`, `sounds`/`effects` (asset refs). Validation: unique ids, positive rate, magazine,
damage; `ammoType` exists.

### 3.2 State and component
`WeaponHolderComponent`: owned weapons, active slot, and per weapon `magazine` and `state` (`READY`, `FIRING`,
`RELOADING`, `SWITCHING`). Reserve ammo is not duplicated: it lives in the holder's `Inventory` as the ammo item, so
pickups, saves and the HUD reuse the item system. A pure-Kotlin `WeaponState` machine (no engine references) handles
cooldown, burst, reload timers and the "cancel reload on switch" rule, so it unit-tests without a scene.

### 3.3 Firing (`WeaponSystem`)
Reads the `weapon.fire`, `weapon.reload`, `weapon.next`, `weapon.prev` actions (a `weapons` input preset, rebindable)
or a script/AI call `WeaponHolderComponent.requestFire()`.
- Hitscan: per pellet, a spread-jittered ray from the aim origin (camera for the player, muzzle for AI) through
  `IPhysics3D` raycast, then `Combat.damageable` and `HealthComponent` damage with falloff. A wall blocks the shot.
- Projectile: spawns the prefab with a `ProjectileComponent` (velocity, gravity, lifetime). Contact (a sweep per step,
  so fast shots do not tunnel) applies damage, optional splash through `Combat.falloff`, then despawns.
- Empty magazine: auto-reload when `autoReload`; `dry-fire` event otherwise.
- Events: `WeaponFired`, `WeaponReloadStarted/Finished`, `AmmoChanged`, `WeaponHit(target, point, damage)`,
  `WeaponSwitched`, `WeaponDryFire`. AIs hear shots through `Combat.loudness`.
- Determinism: spread uses the scene's seeded RNG.

### 3.4 Pickups
`WeaponPickupComponent` (weapon id, or ammo item id plus count) through the existing `InteractionSystem` or trigger
volume. Picking up a weapon already owned converts it to ammo. Respawn timer optional.

### 3.5 Persistence
`WeaponSaves` section `weapons`: owned weapons, active slot, magazines. Reserve ammo is saved with the inventory.
Unknown ids are dropped on load.

### 3.6 HUD
Runtime-UI `AmmoWidget` (magazine / reserve, weapon name, reload progress) and a crosshair with spread feedback.
Strings in `assets/Data/strings/game/hud`, EN+FR.

### 3.7 Script API
`ctx.weapons.give(id)`, `.fire()`, `.reload()`, `.ammo()`, `.onFired { }`, `.onHit { }`.

### 3.8 Editor and CLI/MCP (rule 15)
`WeaponHolderComponent`, `ProjectileComponent`, `WeaponPickupComponent` inspectors, a Weapons window (all edits are
`Command`s), operations `weapon.list/give/ammo.set`. Labels and `.tooltip` keys EN+FR.

### 3.9 FPS template and Showcase
The FPS Arena template gets a rifle (auto hitscan), pistol (semi), shotgun (pellets) and a grenade launcher
(projectile), pickups around the arena, and the AmmoWidget. A Feature Showcase room has a range with target dummies
(health), one weapon of each kind and ammo pickups (rule 9).

## 4. Slices (each at most 50 files, at most 2 domains)

| Slice | Content | Domains |
|---|---|---|
| 90a | Definitions asset, `WeaponState` machine, ammo through `Inventory`, events + unit tests | engine (GPL) |
| 90b | `WeaponHolderComponent`, `WeaponSystem` hitscan, spread, falloff, damage, AI loudness + tests | engine (GPL) |
| 90c | `ProjectileComponent`, projectile and splash, pickups, save section + tests | engine (GPL) |
| 90d | `AmmoWidget`, crosshair, strings EN/FR | gameplay, gameui (GUI) |
| 90e | Script API | scripting (SCR) |
| 90f | Editor window, inspectors, commands, CLI/MCP ops | editor (EDT), cli (CLI) |
| 90g | FPS Arena template weapons, Feature Showcase range, user docs, AI kit | samples (SMP) |

90b to 90g depend on 90a; 90d and 90e are independent.

## 5. Questions for the human

- Q1: the player aims from the camera centre (recommended) or from the muzzle?
- Q2: reserve ammo as inventory items (recommended) or a separate counter on the holder?
- Q3: one `.weapons` asset per game (recommended) or one asset per weapon?
- Q4: ammo and weapon state saved per save slot (recommended)?
- Q5: slices 90d/90e/90f/90g belong to other agents: dispatch them through the lead?
