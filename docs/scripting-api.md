# Script API quick reference and snippets

Same API in every language; `ctx` is the first parameter of each lifecycle function.
The editor's completion popup (EDT-26) shows these entries, generated from `CompletionProvider.apiReference()`.

| Member | Meaning |
|---|---|
| `ctx.entity` (`id`, `name`, `transform.position/rotation/scale`, `getComponent`, `hasComponent`) | The entity the script is attached to |
| `getComponent("RigidBody")` (`mass`, `linearVelocity`, `angularVelocity`, `teleport(position, rotation?)`) | Rigid body. In Play the physics step owns the transform, so move a body with `teleport`: it moves it (rotation in Euler degrees, optional), stops it and restarts its interpolation; false and no move for NaN or infinite input (SCR-16). TypeScript takes `{ x, y, z }` objects for vectors |
| `ctx.scene.find(name)` / `findAll(name)` / `destroy(entity)` | Look up other entities; `destroy` removes an entity and its children once every script has run this frame (their scripts get `onDestroy` next frame) and returns false for the scene root or an entity no longer in the scene (SCR-14) |
| `ctx.scene.restart()` | Restarts the running scene exactly as the pause menu's Restart does, once this frame is done: an exported game reloads the scene as it was at launch (and replays the same random values), editor Play restarts from the pre-play state. Several calls in one frame restart once. False when the game cannot restart (SCR-24) |
| `getComponent("Health")` (`current`, `max`, `dead`) | Health of an entity with a `HealthComponent`, read only: combat (hits, damage) changes it, scripts read it. `dead` turns true once `current` reaches 0. Kotlin: `getComponent<ScriptHealth>()` (SCR-24) |
| `ctx.input` (`isKeyDown`, `isKeyPressed`, `isKeyReleased`, `isMouseButtonDown`, `action`, `isActionDown`, `wasActionPressed`, `pushContext`, `popContext`) | Input; key codes are GLFW codes, e.g. Space = 32. `pushContext(id, priority, blocking)` puts an input context on the stack (`blocking`: `"none"`, `"consume"` or `"all"`) and returns a handle for `popContext`. `pushContext(id)` alone uses the priority and blocking the project sets for that context (Project Settings > Input); a context the project does not define gets `0, "consume"` (SCR-10). The runtime pops a script's contexts when it is destroyed, hot reloaded or fails (INP-10). |
| `ctx.physics` (`gravity`, `raycast`, `raycastHit(from, to)`, `overlapBox(center, halfExtents, yawDegrees)`) | Physics queries; `raycast` returns the hit distance, `raycastHit` the hit itself (`entity`, null on terrain; `point`, `normal`, `distance`) or null (SCR-14); `overlapBox` returns the entities touching the box, nearest first (SCR-12) |
| `ctx.events` (`on`, `emit`) | Custom string-keyed events |
| `ctx.time` (`deltaTime`, `fixedDeltaTime`, `elapsed`) | Timing |
| `ctx.log` (`info`, `warn`, `error`) | Writes to the console Engine tab |
| `ctx.random` (`nextInt(until)`, `nextInt(from, until)`, `nextFloat`, `range(min, max)`, `chance(p)`, `seed`, `stream(name)`, `reseed(seed)`) | Seeded random (ECS-14). `ctx.random` itself is this script's own stream (named `script.<FileName>`); `stream(name)` is a named stream shared by every script and independent of all others. The same seed (Project Settings > Random, `-Dskate.seed`, or `randomSeed` in `game.settings.json`) replays the same values on every Play run |
| `ctx.saves` (`save(slot)`, `load(slot)`, `exists(slot)`, `slots()`, `delete(slot)`) | Save slots of the running game (AST-60 `GameSaves`: terrain state, game clock, registered save sections). Slot names are 1 to 64 letters, digits, `-` or `_`. Slots live in the open project's save folder (`%APPDATA%\<project name>\Saves` on Windows, else `~/.<project name>/saves`), shared with the pause menu (SCR-17). `load` applies the slot at once. Failures (empty slot, another engine version's save, bad name) return false and log a warning; they never stop the script (SCR-15) |
| `ctx.properties` / `ctx.state` / `ctx.reloadCount` | Inspector values / values kept across hot reloads / reload counter |

## Snippets (also offered by completion: type `onUpdate`, `if`, `for`)

Kotlin (`.kts`):
```kotlin
onCreate { ctx -> ctx.log.info("hello ${ctx.entity.name}") }
onUpdate { ctx, dt -> ctx.entity.transform.position.x += dt }
```

TypeScript (`.ts`):
```ts
export function onCreate(ctx: any) { ctx.log.info("hello " + ctx.entity.name); }
export function onUpdate(ctx: any, dt: number) { ctx.entity.transform.position.x += dt; }
```

Lua (`.lua`):
```lua
function onCreate(ctx) ctx.log.info("hello " .. ctx.entity.name) end
function onUpdate(ctx, dt) ctx.entity.transform.position.x = ctx.entity.transform.position.x + dt end
```

Components: Kotlin `ctx.entity.getComponent<ScriptRigidBody>()`; TypeScript/Lua `ctx.entity.getComponent("RigidBody")`.

Scatter items (SCR-18): `getComponent<ScriptScatterItem>()` / `getComponent("ScatterItem")` on an entity a prefab scatter rule spawned (REN-68). Read `ruleId` and `isRecording`; call `detach()` before you move or keep the item (picked up, carried, thrown). It is recorded as taken, exactly like a gameplay `ScatterItem.detach()`: it keeps its world position, becomes an ordinary scene object and does not come back when its chunk reloads. Returns false (and changes nothing) when the entity is not a managed scatter item. Destroying the entity (`scene.destroy`) records it as destroyed instead.

Vehicle (SCR-12): `getComponent<ScriptVehicle>()` / `getComponent("Vehicle")` on an entity with a `VehicleComponent`. Set `throttle` (-1..1), `steering` (-1 left..1 right), `brake` (0..1) and `handBrake` (0..1) every frame or fixed step; read `speed` (m/s, negative in reverse), `forward` and `groundedWheels`. `wheels` lists each wheel's state after the last physics step, in wheel order (PHY-61): `grounded`, `compression` (m), `steerAngle` (radians, positive right), `angularVelocity` (rad/s, positive rolling forward), `rotationAngle`, `load` (N), `longitudinalSlip` and `lateralSlip` (radians). It is a copy (read it again for new values); Lua tables start at 1 (`car.wheels[1]` is wheel 0). For wheel meshes, put a `VehicleWheelComponent` on each wheel's child object instead: physics places it every frame. Example: the Feature Showcase's `ShowcaseVehicle.kts`.

Losing (SCR-24): a game script reads the player's health and restarts the scene when it is dead.

```kotlin
onUpdate { ctx, _ ->
    val health = ctx.scene.find("Player")?.getComponent<ScriptHealth>() ?: return@onUpdate
    if (health.dead) ctx.scene.restart()
}
```

```lua
function onUpdate(ctx, dt)
  local player = ctx.scene.find("Player")
  local health = player and player.getComponent("Health")
  if health and health.dead then ctx.scene.restart() end
end
```

## Navigation and enemy AI (SCR-20)

These calls drive the GPL-74 navigation and enemy AI. They work the same in Kotlin Script, Lua and TypeScript.

- **`ctx.navigation`** works over the scene's baked Navigation:
  - `findPath(from, to)` searches at once and returns `points` (corners, start first), `status` and `complete`.
    `status` is `COMPLETE`, `PARTIAL` (the path ends at the reachable point nearest the goal) or `FAILED` (no points,
    because an end is off the floor or the scene has no navigation).
  - `nearestWalkable(position, maxDistance = 2)` returns the nearest walkable point, or null.
  - `isWalkable(position)` says whether the position is on walkable floor.

  A NaN or infinite input finds nothing.
- **Nav Agent:** `getComponent<ScriptNavAgent>()` / `getComponent("NavAgent")`.
  - Set `destination`, or call `setDestination(position, run)`; either one stops following a target.
  - Set `target` to an entity to follow it; it is matched by name, so the first entity with that name is followed.
  - Setting `destination = null` or calling `stop()` stops the agent.
  - Read `status` (`IDLE`, `PLANNING`, `MOVING`, `ARRIVED`, `UNREACHABLE`, `NO_NAVIGATION`), `arrived` and
    `remainingDistance`. `run` and `speed` can be changed.
- **Enemy AI:** `getComponent<ScriptAi>()` / `getComponent("Ai")`.
  - Read `state` (`IDLE`, `PATROL`, `ALERT`, `INVESTIGATE`, `CHASE`, `ATTACK`, `FLEE`, `DEAD`), `stateTime`, `target`,
    `seesTarget` and `lastKnownPosition`. `faction` can be changed.
  - `alert(entity)` makes the entity its target on its next update.
  - `forceState("FLEE")` enters a state on its next update, whatever the AI perceives. Its brain then carries on from
    that state, so a forced CHASE with no target soon turns to INVESTIGATE. It returns false for an unknown name and for
    `DEAD`, which health decides.
- **Events:** `ctx.events.on("ai.state_changed")` and `on("ai.target_spotted")` (also available as
  `ScriptAiEvents.STATE_CHANGED` / `TARGET_SPOTTED`). The payloads are:
  - `{ entity, from, to }` (`ScriptAiStateChange`);
  - `{ entity, target }` (`ScriptAiTargetSpotted`).

  Events are sent before the scripts' next update. A handler that throws disables only its own script.
- **Noises:** `ctx.events.publishNoise(position, loudness)` makes a noise from this script's entity. An AI hears it
  within `loudness` × its hearing range (m) and goes to investigate.

```kotlin
onCreate { ctx ->
    ctx.events.on(ScriptAiEvents.STATE_CHANGED) { e ->
        val change = e as ScriptAiStateChange
        if (change.to == "DEAD") ctx.log.info("${change.entity.name} is down")
    }
}
onUpdate { ctx, _ ->
    val guard = ctx.scene.find("Guard")?.getComponent<ScriptAi>() ?: return@onUpdate
    if (ctx.input.wasActionPressed("whistle")) ctx.events.publishNoise(ctx.entity.transform.position, 15f)
    if (guard.state == "IDLE") guard.forceState("PATROL")
}
```

## Exported games (SCR-19)

The export compiles every packed `.kts` script to classes (`skate/scripts/` in `game.bin`: one jar per script source and an index keyed by the source's SHA-256), so the game runs Kotlin scripts without the Kotlin compiler. That is what Android needs (TLG-12), and desktop games use it too. The editor still compiles at run time and hot reloads. An exported game whose script has no precompiled class (an export made before SCR-19) compiles it at run time on desktop. A script that does not compile at export is logged as a warning and fails the same way in the game. Lua scripts are packed as source and interpreted. TypeScript and JavaScript scripts cannot run on Android: the Android export stops with a message naming them (`androidUnsupportedScripts`).
