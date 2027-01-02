# Script API quick reference and snippets

Same API in every language; `ctx` is the first parameter of each lifecycle function.
The table below is an overview with behaviour notes. Every type and member with its signature is listed in the
[API reference](#api-reference) at the end, generated from the same index (`ApiIndex`) as the editor's completion
popup (EDT-26) and the AI kit's `script-api.md`.

| Member | Meaning |
|---|---|
| `ctx.entity` (`id`, `name`, `transform.position/rotation/scale/orientation`, `transform.setOrientation(q)`, `getComponent`, `hasComponent`) | The entity the script is attached to. `rotation` is live Euler degrees (`rotation.y += 90 * dt` turns it); `orientation` is the same rotation as a quaternion (`{x, y, z, w}` in Lua and TypeScript), a copy: read it again after a change, and set it with `setOrientation(q)` (or `transform.orientation = q` in Lua). `position`, `rotation` and `scale` are relative to the parent; `transform.worldPosition` and `transform.worldOrientation` are where the entity is in the world, see [Where a bone or a child is](#where-a-bone-or-a-child-is) |
| `getComponent("RigidBody")` (`mass`, `linearVelocity`, `angularVelocity`, `gravityScale`, `useCCD`, `teleport(position, rotation?)`) | Rigid body. In Play the physics step owns the transform, so move a body with `teleport`: it moves it (rotation in Euler degrees, optional), stops it and restarts its interpolation; false and no move for NaN or infinite input (SCR-16). `gravityScale` multiplies the world gravity on the body (0 floats, negative rises; NaN is ignored) and `useCCD = true` makes a fast, small body (a snowball) sweep its path instead of passing through thin walls; both apply at once, on a body spawned this frame too (SCR-51). A character body reads `useCCD` false and ignores writes. TypeScript takes `{ x, y, z }` objects for vectors |
| `ctx.scene.find(name)` / `findAll(name)` / `destroy(entity)` | Look up other entities; `destroy` removes an entity and its children once every script has run this frame (their scripts get `onDestroy` next frame) and returns false for the scene root or an entity no longer in the scene (SCR-14). In a project-script system the entities go once the system's step has run (SCR-38) |
| `ctx.scene.restart()` | Restarts the running scene exactly as the pause menu's Restart does, once this frame is done: an exported game restores the current scene as it was when it became current (and replays the same random values), editor Play restarts from the pre-play state. Several calls in one frame restart once. False when the game cannot restart (SCR-24) |
| `ctx.scene.load(name)` | Enters the scene named `name` (its file name, `Level1` for `Assets/Scenes/Level1.scene`) once this frame is done, in every language. False when no such scene exists. The scene is always entered **as saved**, in the editor's Play, headless runs and an exported game alike, even when it was entered before or is the running scene: moved objects are back, removed ones too, and its scripts start over (`onCreate`). Values that must survive the change (score, coins, what was opened) go in `ctx.saves.data`. In Play, "as saved" is how the scene was when Play started, unsaved edits included. Stop and the end of a headless run put every visited scene back (SCR-39, ECS-98) |
| `ctx.scene.name` | Name of the running scene, in every host |
| `getComponent("Health")` (`current`, `max`, `dead`) | Health of an entity with a `HealthComponent`, read only: combat (hits, damage) changes it, scripts read it. `dead` turns true once `current` reaches 0. Kotlin: `getComponent<ScriptHealth>()` (SCR-24) |
| `ctx.input` (`isKeyDown`, `isKeyPressed`, `isKeyReleased`, `isMouseButtonDown`, `action`, `isActionDown`, `wasActionPressed`, `pushContext`, `popContext`, `player`, `playerCount`, `isConnected`) | Input; key codes are GLFW codes, e.g. Space = 32. `pushContext(id, priority, blocking)` puts an input context on the stack (`blocking`: `"none"`, `"consume"` or `"all"`) and returns a handle for `popContext`. `pushContext(id)` alone uses the priority and blocking the project sets for that context (Project Settings > Input); a context the project does not define gets `0, "consume"` (SCR-10). The runtime pops a script's contexts when it is destroyed, hot reloaded or fails (INP-10). Local multiplayer is one gamepad per player: `ctx.input.player(n)` (0-based, 0 = first gamepad) reads the same actions from that player's pad only (its key and mouse reads are always false; the keyboard stays with `ctx.input`), `isConnected` is false while their pad is unplugged (their input is then neutral) and `playerCount` counts the players with a pad (INP-34). |
| `ctx.physics` (`gravity`, `raycast`, `raycastHit(from, to)`, `overlapBox(center, halfExtents, yawDegrees)`) | Physics queries; `raycast` returns the hit distance, `raycastHit` the hit itself (`entity`, null on terrain; `point`, `normal`, `distance`) or null (SCR-14); `overlapBox` returns the entities touching the box, nearest first (SCR-12) |
| `ctx.events` (`on`, `emit`) | Custom string-keyed events. Scripts run `onCreate` in scene order, and an event emitted in `onCreate` is held until every script of the scene has run its first `onCreate` (one still compiling included), then sent before any `onUpdate`: a script created later still receives it if it subscribes in its own `onCreate`. Events emitted anywhere else are sent at once (SCR-54) |
| `ctx.time` (`deltaTime`, `fixedDeltaTime`, `elapsed`) | Timing, in seconds: the last frame, one physics step (1 / the project's physics rate) and since Play started. In `onFixedUpdate`, `deltaTime` is the fixed step too. See [Fixed steps](#fixed-steps-onfixedupdate) |
| `ctx.log` (`info`, `warn`, `error`) | Writes to the console Engine tab |
| `ctx.random` (`nextInt(until)`, `nextInt(from, until)`, `nextFloat`, `range(min, max)`, `chance(p)`, `seed`, `stream(name)`, `reseed(seed)`) | Seeded random (ECS-14). `ctx.random` itself is this script's own stream (named `script.<FileName>`); `stream(name)` is a named stream shared by every script and independent of all others. The same seed (Project Settings > Random, `-Dskate.seed`, or `randomSeed` in `game.settings.json`) replays the same values on every Play run |
| `ctx.saves` (`save(slot)`, `load(slot)`, `exists(slot)`, `slots()`, `delete(slot)`) | Save slots of the running game (AST-60 `GameSaves`: terrain state, game clock, registered save sections). Slot names are 1 to 64 letters, digits, `-` or `_`. An exported game's slots live in the player's save folder (`%APPDATA%\<project name>\Saves` on Windows, else `~/.<project name>/saves`), the slots of Play in the editor in the project's `.skate/user/saves`; both are shared with the pause menu (SCR-17). `load` applies the slot at once. Failures (empty slot, another engine version's save, bad name) return false and log a warning; they never stop the script (SCR-15) |
| `ctx.saves.data` (Lua and TypeScript: `ctx.saves.get(key)`, `set(key, value)`, `remove(key)`) | The game's own values (coins, unlocked levels, the player's position), shared by every script across scenes, kept in every slot `save` writes and put back by `load` and the pause menu's Load; event `saves.loaded` follows each load. Values: null, booleans, numbers, text, `Vector3f` (Lua: a table with `x`, `y`, `z`), lists and string-keyed maps of these; another type is left out of the save with a warning. Emptied when Play starts (SCR-40) |
| `ctx.game` (`masterVolume`, `musicVolume`, `effectsVolume`, `uiVolume`, `frameRate`, `frameRates`, `fullscreen`, `language`, `setLanguage(code)`, `paused`, `quit()`) | What the pause menu changes, for a game's own menus: `masterVolume` 0 to 1 (clamped, NaN ignored), `musicVolume`, `effectsVolume` and `uiVolume` the same for each mixer bus, `frameRate` (one of `frameRates`) and `fullscreen` are the pause menu's own saved settings, see [Player settings](#player-settings-volume-frame-rate-display-scr-69); `setLanguage("fr")` switches the UI text at once and is kept for the next run (`game.settings.json`); `quit()` quits once the frame is done (the exported game closes, editor Play stops) and returns false where quitting is unavailable (SCR-40); `paused = true` freezes the game as the pause menu does (physics, animation and script updates stop) and `false` resumes it; while paused, scripts still get their events (`game.pause_requested` with `source` `key`, `back` or `background`, `ui.clicked`) but not `onUpdate`, so a script's own pause screen can resume; outside Play and in an online game (it must not stop for the others) it stays false (SCR-49, NET-40) |
| `ctx.controls` (`actions`, `action(id)`, `listen(device, timeout, onDone)`, `listening`, `cancel()`, `conflicts(action, binding)`, `rebind(action, binding, onConflict, slot)`, `add(action, binding, onConflict, scale)`, `remove(action, slot)`, `reset(action)`, `resetAll()`) | Lets players rebind the game's actions at run time, on the keyboard, the mouse and the gamepad. See [Rebinding controls](#rebinding-controls-inp-40) (INP-40) |
| `ctx.leaderboards` (`submit(board, score, details, onDone)`, `top(board, count, onResult)`, `aroundMe(board, range, onResult)`, `setName(name, onDone)`, `isOnline`, `name`) | The game's online leaderboards on the Skate online service, declared in the project's Online settings; a local board on the player's computer answers (`online = false`) when the service is unreachable or not configured, and offline scores are sent when it answers again. Calls return at once; the callback runs later on the game's thread, and is dropped if the script was destroyed or reloaded meanwhile. Undeclared boards and out-of-bounds scores answer `ok = false` with a console line (SCR-46) |
| `ctx.net` (`host(options)`, `join(code, options)`, `joinAddress(address, options)`, `leave()`, `failureCause`, `players`, `localPlayer`, `shared`, `send(name, payload, to)`, `on(name, handler)`, `input(playerId)`, `spawn(prefab, owner, position, rotation)`, `isMine(entity)`, `loadScene(name)`) | The game's online session, started with each Play run and each exported game. Offline the game is its own host with one local player, so the same script runs in single player. Results and changes arrive on `ctx.events` as `net.*` events. Message handlers run like leaderboard callbacks: dropped once the script is gone. Names and shared keys starting with `skate.` belong to the engine and are refused (SCR-47) |
| `ctx.stats` (`get(stat)`, `base(stat)`, `setBase(stat, value)`, `addModifier(stat, op, amount, source, duration)`, `removeBySource(source)`, `of(entity)`, `onChanged(handler)`) | The attributes (health, speed, ...) of the script's own entity, from its Stats component; `of(entity)` is another entity's. An entity without the component or an undeclared stat reads 0, ignores writes and logs once. See [Stats and quests](#stats-and-quests) |
| `ctx.quests` (`start(id)`, `report(quest, objective, amount)`, `complete(quest, objective)`, `fail(id)`, `state(id)`, `progress(quest, objective)`, `rewards(id)`, `onCompleted(handler)`) | The game's quests, declared in its quests asset, with state and progress kept in every save slot. `rewards` lists what the quest gives (`kind`, `id`, `amount`). An undeclared quest or objective is ignored and logged once. See [Stats and quests](#stats-and-quests) |
| `ctx.currency` (`balance(id)`, `add(id, amount)`, `spend(id, amount)`, `canAfford(cost)`, `onChanged(handler)`) | The player's wallet, for the currencies the game declares, kept in every save slot. `add` returns the amount added after the maximum; `spend` returns false, with no change, when the balance is short. An undeclared currency reads 0 and ignores changes. See [Currency, shops, achievements and weapons](#currency-shops-achievements-and-weapons) |
| `ctx.shop` (`buy(shop, item, quantity)`, `sell(shop, item, quantity)`, `stock(shop, item)`, `onPurchased(handler)`) | The game's shops, trading between the wallet and the Inventory of the script's own entity. `buy` and `sell` return false, with no change, when stock, money, room or items are short; `stock` is -1 when unlimited. See [Currency, shops, achievements and weapons](#currency-shops-achievements-and-weapons) |
| `ctx.achievements` (`report(id, amount)`, `unlock(id)`, `progress(id)`, `goal(id)`, `isUnlocked(id)`, `onUnlocked(handler)`) | The game's achievements, declared in its achievements asset, with progress kept in every save slot. `goal` is the progress that unlocks one, so a panel shows `progress` / `goal`. An undeclared one is ignored and logged once; unlocking twice does nothing. See [Currency, shops, achievements and weapons](#currency-shops-achievements-and-weapons) |
| `ctx.weapons` (`active`, `owned`, `has(weapon)`, `give(weapon, ammo)`, `fire(hold)`, `releaseFire()`, `reload()`, `detonate()`, `switchTo(weapon)`, `ammo(weapon)`, `onFired(handler)`, `onHit(handler)`) | The weapons the script's own entity carries in its WeaponHolder component. An unknown weapon, or an entity without the component, returns false and is logged. See [Currency, shops, achievements and weapons](#currency-shops-achievements-and-weapons) |
| `ctx.skills` (`level`, `xp`, `xpToNext`, `points`, `rank(skill)`, `canUnlock(skill)`, `unlock(skill)`, `refund(skill)`, `respec(tree)`, `grant(skill)`, `addXp(amount)`, `addPoints(amount)`, `activate(skill)`, `canActivate(skill)`, `cooldown(skill)`, `setSlot(slot, skill)`, `of(entity)`, `onUnlocked(handler)`, `onLevelUp(handler)`, `onActivated(handler)`) | The skills of the script's own entity, from its Skills component and the game's skills asset; `of(entity)` is another entity's. Without the component, or for an undeclared skill, numbers read 0, nothing changes and it logs once. See [Skills](#skills) |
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

Vehicle (SCR-12): `getComponent<ScriptVehicle>()` / `getComponent("Vehicle")` on an entity with a `VehicleComponent`. Set `throttle` (-1..1), `steering` (-1 left..1 right), `brake` (0..1) and `handBrake` (0..1) every frame or fixed step; read `speed` (m/s, negative in reverse), `forward` and `groundedWheels`. `wheels` lists each wheel's state after the last physics step, in wheel order (PHY-61): `grounded`, `compression` (m), `steerAngle` (radians, positive right), `angularVelocity` (rad/s, positive rolling forward), `rotationAngle`, `load` (N), `longitudinalSlip`, `lateralSlip` (radians), `contactPoint` (world space) and `contactSurface` (the surface id under the wheel, e.g. `"grass"`, from the mesh material or the terrain splat; PHY-80); both are null (nil in Lua) while the wheel is airborne. It is a copy (read it again for new values); Lua tables start at 1 (`car.wheels[1]` is wheel 0). For wheel meshes, put a `VehicleWheelComponent` on each wheel's child object instead: physics places it every frame. Example: the Feature Showcase's `ShowcaseVehicle.kts`.

Engine speed and gear (SCR-75): `car.rpm` and `car.gear` are read only and have the same names in Kotlin, Lua and TypeScript; both are the values after the last physics step.

- `rpm` goes from the vehicle's `engine.minRpm` (idle, 1000 by default) to `engine.maxRpm` (6000). It is never negative, in reverse either.
- `gear` is `1` for first gear and up, `0` for neutral and `-1` for the first reverse gear (`-2` for a second one). An automatic gearbox is in neutral until the first throttle, and goes back to neutral when the car comes to rest without throttle. A manual one starts in neutral.
- Before the first physics step, and on a vehicle with no `RigidBody3D`, both are `0`.
- Every vehicle has engine settings, so neither is ever null. A vehicle that drives no wheel (the `SLED` preset) idles, revs and shifts with the throttle although nothing moves it: ignore both there. With `engine.maxTorque` 0 the engine never revs by itself: `rpm` stays at idle, or follows the wheels when they roll in gear.

```lua
local car = ctx.entity.getComponent("Vehicle")
local name = car.gear < 0 and "R" or car.gear == 0 and "N" or tostring(car.gear)
ctx.log.info(name .. " " .. math.floor(car.rpm))
```

Computer-driven cars (GPL-151): `getComponent<ScriptVehicleDriver>()` / `getComponent("VehicleDriver")` on a car with a Vehicle Driver, and `getComponent<ScriptDrivingPath>()` / `getComponent("DrivingPath")` on the object with the Driving Path. What a race needs:

- **Grid:** `line.pointAt(-8f, 3f)` is 8 m before the start line (the path's first point) and 3 m to the right; `directionAt(-8f)` is the way to face. Move the car there with `ScriptRigidBody.teleport`, and keep `driver.driving` false until the start.
- **Order:** compare `lap * length + distance`. A car on the grid has `lap` 0, so a driver has finished three laps when `lap` reaches 4. For the player's car, use `line.distanceAt(position)` and your own lap count.
- **Race again:** teleport the cars to the grid, then set `lap = 0` in the same frame.
- **Stuck:** a driver gets itself back on the road. `putBack()` does it at once, as soon as the place is free.

`pointAt`, `directionAt` and `distanceAt` return null (nil in Lua) while the path has too few points: two, or three for a loop.

```kotlin
import kotlin.math.atan2

onCreate { ctx ->
    val line = ctx.scene.find("RacingLine")?.getComponent<ScriptDrivingPath>() ?: return@onCreate
    val way = line.directionAt(-8f) ?: return@onCreate
    val place = line.pointAt(-8f, 3f)?.add(0f, 1f, 0f) ?: return@onCreate
    val yaw = Math.toDegrees(atan2(way.x, way.z).toDouble()).toFloat()
    ctx.entity.getComponent<ScriptRigidBody>()?.teleport(place, Vector3f(0f, yaw, 0f))
    ctx.entity.getComponent<ScriptVehicleDriver>()?.skill = 0.7f
}
```

```lua
function onUpdate(ctx, dt)
  local line = ctx.scene.find("RacingLine").getComponent("DrivingPath")
  local driver = ctx.entity.getComponent("VehicleDriver")
  local mine = line.distanceAt(ctx.scene.find("Car").transform.worldPosition)
  ctx.log.info("lap " .. driver.lap .. ", " .. math.floor(driver.distance - mine) .. " m ahead of you")
  if driver.lap >= 4 then driver.driving = false end
end
```

```typescript
export function onUpdate(ctx: any, dt: number) {
  const driver = ctx.entity.getComponent("VehicleDriver");
  if (driver.lap >= 4) driver.driving = false;
}
```

Sound and colour (SCR-77): press Space to switch a radio on and off; it glows while it plays.

```lua
function onUpdate(ctx, dt)
  local radio = ctx.entity.getComponent("AudioSource")
  if ctx.input.isKeyPressed(32) then
    if radio.isPlaying then radio.stop() else radio.play() end
  end
  ctx.entity.getComponent("Material").emissive = { x = 0, y = radio.isPlaying and 1 or 0, z = 0 }
end
```

```typescript
export function onUpdate(ctx: any, dt: number) {
  const radio = ctx.entity.getComponent("AudioSource");
  if (ctx.input.isKeyPressed(32)) radio.isPlaying ? radio.stop() : radio.play();
  ctx.entity.getComponent("Material").emissive = { x: 0, y: radio.isPlaying ? 1 : 0, z: 0 };
}
```

A sign that counts (SCR-68): a World Text shows the seconds since Play and turns red after ten.

```kotlin
var time = 0f
onUpdate { ctx, dt ->
    time += dt
    val sign = ctx.scene.find("Sign")?.getComponent<ScriptWorldText>() ?: return@onUpdate
    sign.key = ""
    sign.text = time.toInt().toString()
    if (time > 10f) sign.color = Vector4f(1f, 0f, 0f, 1f)
}
```

```lua
local time = 0
function onUpdate(ctx, dt)
  time = time + dt
  local sign = ctx.scene.find("Sign").getComponent("WorldText")
  sign.key = ""
  sign.text = tostring(math.floor(time))
  if time > 10 then sign.color = { x = 1, y = 0, z = 0 } end
end
```

```typescript
let time = 0;
export function onUpdate(ctx: any, dt: number) {
  time += dt;
  const sign = ctx.scene.find("Sign").getComponent("WorldText");
  sign.key = "";
  sign.text = Math.floor(time);
  if (time > 10) sign.color = { x: 1, y: 0, z: 0 };
}
```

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

## Fixed steps: `onFixedUpdate`

`onFixedUpdate(ctx, dt)` runs once before each physics step, at the project's physics rate (Project Settings > Physics
rate, 60 by default). At 120 steps per second it runs 120 times per second with `dt` 1/120; at 30, 30 times with 1/30.
This holds in editor Play, headless runs, exported games and dedicated servers, in every script language. What it sets
on a body (velocity, throttle, `teleport`) counts in the step that follows.

- A frame has as many fixed steps as the time asks for: at 120 steps and 60 frames per second it has two, at 30 every
  other frame has none. Read key presses (`wasActionPressed`) in `onUpdate`, or a press can be missed or seen twice.
- After a slow frame, scripts catch up together with physics: at most 5 steps in one frame (2 on Android), and the rest
  of the lost time is dropped, so the game slows down instead of stalling. Scripts and physics never get out of step.
- `ctx.time.fixedDeltaTime` is `dt` everywhere, `onUpdate` included. `ctx.time.elapsed` advances once per frame.
- A script's first `onFixedUpdate` comes after its `onCreate`. None runs while the game is paused or shows a replay.

## Spawning, enabling and reparenting (SCR-43)

`ctx.scene.spawn(prefab, position?, parent?)` creates a prefab in the running scene at once and returns its entity:
a project prefab by asset path relative to the project folder (`Assets/Prefabs/Snowball.prefab`) or an engine prefab
by id (`crate`, `barrel`, `bench`, `point_light`, `spawn_point`, any id of the editor's prefab library, case ignored).
`position` is a world position (the prefab's own when left out); `parent` hangs it under another entity. Its scripts
start on the next frame, and a dynamic body exists once physics has stepped: set its velocity from the next frame.
`spawnPrimitive(shape, position?, parent?, body?)` creates a `cube` (1 m), `sphere` (1 m across), `cylinder` (1 m
across, 2 m tall) or `plane` (10 m × 10 m) with a fitting collider and a `"static"` (default), `"dynamic"` or `"none"` body. Both return null and
warn in the console for an unknown prefab or shape, a NaN position or a parent outside the scene.

`entity.active = false` disables an entity: systems skip it, its own scripts get `onDestroy` (and `onCreate` again
when it is active), and it and its children are not drawn; children keep their own flag. An inactive entity and its
children also leave the physics simulation: their bodies do not move, collide or answer raycasts. Active again, they
return at their Transform, at rest; a velocity set while inactive applies on return. `entity.visible = false` only
hides it. `entity.parent` is the entity it hangs under (null at the top); `entity.setParent(other)` moves it
under `other` (null: the top of the scene) and keeps its world position unless the second argument is false. It
returns false, and nothing moves, for a cycle or an entity outside the running scene. `entity.children` lists the
entities directly under it, in hierarchy order (a 1-based table in Lua, an array in TypeScript): find a part of a
spawned prefab by name with `children.firstOrNull { it.name == "Wheel" }` instead of a scene-wide `find` (SCR-51).

```kotlin
onUpdate { ctx, _ ->
    if (!ctx.input.wasActionPressed("fire")) return@onUpdate
    val ball = ctx.scene.spawn("Assets/Prefabs/Snowball.prefab", ctx.entity.transform.position) ?: return@onUpdate
    val hand = ctx.scene.find("Hand") ?: return@onUpdate
    ball.setParent(hand) // carried until thrown: ball.setParent(null)
}
```

```lua
function onCreate(ctx)
  local crate = ctx.scene.spawn("crate", {x = 0, y = 1, z = 4})
  crate.active = false   -- parked until needed
  crate.active = true
  crate.setParent(ctx.entity)
end
```

```typescript
export function onCreate(ctx: any) {
  const post = ctx.scene.spawnPrimitive("cylinder", { x: 2, y: 0, z: 0 });
  post.visible = false;
  post.setParent(ctx.entity, false); // keep its local offset instead
}
```

## Loading prefabs ahead: a loading screen

The first spawn of a prefab reads its models, textures, materials and clips, and a large one stops the game while it
does. `ctx.scene.preload(prefabs, onReady?)` reads them in the background while the game runs, so the spawn that follows
stops nothing. It takes a list of prefabs, named as for `spawn`, and returns what it has loaded so far: `progress`
(0 to 1), `ready`, `failures` (what could not be loaded, and why) and `cancelled`. `onReady` gets the same object, once,
before the scripts' next update. Call it once, in `onCreate`, not every frame.

A loading screen is a scene of its own: a canvas with a UI Progress Bar named `LoadingBar`, and one of these scripts. It loads
the riders, moves the bar, then enters `Level1`, which spawns them:

```kotlin
var riders: ScriptPreload? = null
onCreate { ctx ->
    riders = ctx.scene.preload(listOf("Assets/Prefabs/RiderA.prefab", "Assets/Prefabs/RiderB.prefab")) { loaded ->
        loaded.failures.forEach { ctx.log.warn(it) }
        ctx.scene.load("Level1")
    }
}
onUpdate { ctx, _ ->
    ctx.scene.find("LoadingBar")?.getComponent<ScriptUiProgressBar>()?.value = riders?.progress ?: 0f
}
```

```lua
local riders
function onCreate(ctx)
  riders = ctx.scene.preload({ "Assets/Prefabs/RiderA.prefab", "Assets/Prefabs/RiderB.prefab" }, function(loaded)
    for _, failure in ipairs(loaded.failures) do ctx.log.warn(failure) end
    ctx.scene.load("Level1")
  end)
end
function onUpdate(ctx, dt)
  ctx.scene.find("LoadingBar").getComponent("UiProgressBar").value = riders.progress
end
```

```typescript
let riders: any;
export function onCreate(ctx: any) {
  riders = ctx.scene.preload(["Assets/Prefabs/RiderA.prefab", "Assets/Prefabs/RiderB.prefab"], (loaded: any) => {
    loaded.failures.forEach((failure: string) => ctx.log.warn(failure));
    ctx.scene.load("Level1");
  });
}
export function onUpdate(ctx: any, dt: number) {
  ctx.scene.find("LoadingBar").getComponent("UiProgressBar").value = riders.progress;
}
```

- The sounds, UI images and scripts of a prefab are **not** loaded ahead: they load when it spawns, as without a preload.
- A scene change (`ctx.scene.load`, a restart) **cancels what is still loading**, and `onReady` is never called. Wait for
  `onReady` before you change scene. What is already loaded stays loaded, so the next scene spawns it at once.
- To load behind a menu, call it in the menu's `onCreate` and let the player start when `ready` is true.
- A prefab that is missing or broken is listed in `failures` and logged once; the others load. A spawn before `ready`
  works too: it waits for what it needs.
- It also takes the path of a model, texture, material (`.skmat`) or clip, for `ScriptRenderer.setModel` and the like.
- A headless run (`scene.run`, `skate run`) plays its frames faster than files load: give it more frames to reach `ready`.

## Swapping models and materials (SCR-91)

One entity can show any model and material, so a game needs no hidden entity per look:

```kotlin
onCreate { ctx ->
    val sled = ctx.entity.getComponent<ScriptRenderer>() ?: return@onCreate
    sled.setModel("Assets/Models/SledGold.glb")
    sled.setMaterial("Assets/Materials/Gold.skmat")
}
```

```lua
function onCreate(ctx)
  local sled = ctx.entity.getComponent("Renderer")
  sled.setModel("Assets/Models/SledGold.glb")
  sled.setMaterial(nil) -- the materials of the model itself
end
```

```typescript
export function onUpdate(ctx: any, dt: number) {
  const sled = ctx.entity.getComponent("Renderer");
  if (ctx.input.wasActionPressed("game.next") && !sled.loading) sled.setModel("Assets/Models/SledGold.glb");
}
```

- The files are read in the background, so the game keeps running: the entity keeps its old look for a few frames,
  longer for a large file, then its model and material change in the same frame. `loading` is true meanwhile; `model`
  and `material` are the paths of what it shows now. The last path asked for wins, and asking for it again does nothing.
- A file that is missing or cannot be read logs one error with the entity and the path, and the entity keeps its look.
  A material whose image is missing shows the default image, as in a scene.
- **A model that is loaded already shows in the frame of the call**: one that was shown before, that an object of the
  scene uses, or that `ctx.scene.preload` loaded. Entities that ask in one frame change in one frame, so a sled made of
  several parts never shows half of each look: preload the models of a look, then set every part. Two cases take a frame
  or more even then: a material (`setMaterial` with a path), and an animated entity that gets another skeleton.
- Each entity gets its own copy of a material: `ScriptMaterial.color` changes that entity only, until its next
  `setMaterial`.
- A material that the entity already has covers the new model too: call `setMaterial(null)` to see the model's own.
- Only the look changes. Colliders, transform and scale stay, and other players in an online game do not see it unless
  their own script does the same. An animated entity takes the skeleton of its new model, so its clips must fit it.
- An export packs the files a script names between quotes, as for prefabs. A path put together at run time
  (`"Assets/Models/" + name`) is not found: write the full paths in a list instead.

## Collisions and triggers (SCR-45)

An entity's script gets four contact callbacks: `onCollisionEnter(ctx, hit)` when its body starts touching another
(`hit.other`, `hit.impulse`, `hit.point`, `hit.normal`, which points away from `other`), `onCollisionExit(ctx, other)`
when they part, and `onTriggerEnter(ctx, other)` / `onTriggerExit(ctx, other)` when it enters or leaves a trigger, or
when something enters or leaves its own trigger. `impulse` is the closing speed times the reduced mass, the same on
every physics backend: 0 for a resting touch, larger the harder the hit. Destroying either entity sends no
`onCollisionExit`.

Any script can also listen to every contact: `ctx.events.on("physics.collision")` (payload `ScriptCollision`, sent
once for each of the two entities), `"physics.collision_ended"`, `"physics.trigger_entered"` and
`"physics.trigger_exited"` (payload `ScriptContact`: `self`, the trigger for trigger events, and `other`). Project
scripts use `hooks.on` with the same names. Callbacks and handlers run before the scripts' next update; one that
throws disables its script and the console shows the file and line.

```kotlin
onCollisionEnter { ctx, hit ->
    if (hit.impulse > 20f) ctx.log.info("Snowball smashed into ${hit.other.name}")
}
onTriggerEnter { ctx, other -> if (other.name == "Gate") ctx.log.info("Through the gate") }
```

```lua
function onCollisionEnter(ctx, hit)
  if hit.other.name == "Player" then ctx.scene.destroy(ctx.entity) end
end
```

```typescript
export function onCreate(ctx: any) {
  ctx.events.on("physics.trigger_entered", (c: any) => ctx.log.info(c.other.name + " passed " + c.self.name));
}
```

## Breaking props (SCR-92)

A prop with a **Destructible** component tells scripts when it breaks, whatever broke it: a shot, a blast, a hard
collision or another script's damage. Listen for `"physics.fractured"`; the payload (`ScriptBreak`) is:

- `target`: the prop. It may have left the scene already, but its name, transform and components still read. A prop that
  leaves remains stays in the scene, hidden; destroy it to take the remains away.
- `attacker`: who fired the shot or set off the blast, or the object the prop collided with. Null when nobody is known: an
  exploding barrel's blast, or a break that a server sent to this player.
- `point`: where it was hit, in world space. `impulse`: how hard it collided, in newton-seconds (0 for damage).
  `surface`: the surface of its Destructible (`wood`, `glass`, ...).

The event is sent once per prop, before the scripts' next update. Its debris breaking into smaller pieces sends none, nor
does a prop that a loaded save shows already broken. To ask about one prop at any time, read `broken` on
`getComponent<ScriptDestructible>()` / `getComponent("Destructible")`: it is also true after such a load. Do not test
`visible`: a script can hide a whole prop.

```kotlin
onCreate { ctx ->
    ctx.events.on("physics.fractured") { e ->
        val b = e as ScriptBreak
        ctx.log.info("${b.target.name} was broken by ${b.attacker?.name ?: "nobody"}")
    }
}
```

```lua
function onCreate(ctx)
  ctx.events.on("physics.fractured", function(b)
    if b.attacker and b.attacker.name == "Player" then ctx.events.emit("score.changed", 10) end
  end)
end
```

```typescript
export function onUpdate(ctx: any, dt: number) {
  const vase = ctx.scene.find("Vase");
  if (!vase || vase.getComponent("Destructible").broken) ctx.log.info("The vase is gone");
}
```

## What a character is doing (SCR-93)

`getComponent<ScriptCharacter>()` / `getComponent("Character")` on a character that walks, traverses or swims (it has a
Locomotion, Traversal or Swim component) reads its state now. An event tells each change once, before the scripts' next
update.

| Read | Values | Event | Payload |
|---|---|---|---|
| `traversal` | `NONE`, `VAULT`, `GRAB`, `HANG`, `SHIMMY`, `CLIMB_UP`, `DROP`, `STEP_UP`, `WALL_CLIMB`, `LADDER`, `WALL_RUN`, `POLE`, `BARS`, `SWING`, `WALL_RUN_SIDE`, `JUMP_BACK`, `HOP`, `GET_DOWN` | `character.traversal` | `character`, `from`, `to` |
| `posture` | `STAND`, `CROUCH`, `CRAWL`, `SLIDE`, `BALANCE` | `character.posture` | `character`, `from`, `to` |
| `swim` | `NONE`, `TREAD`, `SURFACE_SWIM`, `DIVE`, `UNDER_IDLE`, `UNDER_SWIM`, `SURFACING`, `DIVE_IN` | `character.swim` | `character`, `from`, `to` |
| `grounded` | true or false | `character.grounded` | `character`, `grounded` |
| | | `character.move_refused` | `character`, `move`, `reason` |

- The events need a character with a Player Controller and a Ground State, as the templates' characters have.
- `posture` is `STAND` in the air, in a traversal move, swimming and riding. `grounded` is false in a traversal move and
  while swimming.
- The first ground a character finds within half a second of its start sends no `character.grounded`: the scene put it
  there.
- `swim.surfaced`, `swim.dived` and `swim.breath` still tell their own moments, with the swimmer in `body`.

`character.move_refused` tells why a move did not start. `move` is the traversal state it would have started. It is sent
for each jump press at an obstacle that could not be taken, and once for a move that starts without a press (running into
a box to vault, pushing the stick up on a ledge) until it stops being refused. A jump with nothing ahead, or at a move
switched off on the Traversal component, sends none. `reason` is one of:

| Reason | Meaning |
|---|---|
| `TOO_HIGH` | No edge as high as the character can reach. |
| `TOO_FAR` | Too far from it. |
| `TOO_CLOSE` | Too close to it to vault. |
| `ANGLE` | Not facing it squarely enough. |
| `TOO_DEEP` | Its top goes on too far to vault over. |
| `TOO_NARROW` | The edge is too short for both hands. |
| `TOO_SLOW` | The run-up is too slow to run up the wall. |
| `NO_LANDING` | Nothing to land on behind it. |
| `NO_HEADROOM` | No room above the edge for the hands, or on the top to stand. |
| `BLOCKED` | Something else is in the way: a beam over the box, a wall behind it, something under the ledge. |
| `OUT_OF_REACH` | The move cannot stretch that far: the landing or the top is too low, too high or too far for it. |

```kotlin
onCreate { ctx ->
    ctx.events.on("character.move_refused") { e ->
        val refused = e as Map<*, *>
        ctx.scene.find("Hint")?.getComponent(ScriptUiText::class)?.text = "${refused["move"]}: ${refused["reason"]}"
    }
}

onUpdate { ctx, dt ->
    val runner = ctx.scene.find("Runner")?.getComponent(ScriptCharacter::class) ?: return@onUpdate
    ctx.scene.find("State")?.getComponent(ScriptUiText::class)?.text = "${runner.traversal} ${runner.posture}"
}
```

```lua
function onCreate(ctx)
  ctx.events.on("character.traversal", function(e)
    if e.to == "WALL_RUN" then ctx.events.emit("score.changed", 10) end
  end)
end
```

```typescript
export function onCreate(ctx: any) {
  ctx.events.on("character.grounded", (e: any) => {
    if (e.grounded) ctx.log.info(e.character.name + " landed");
  });
}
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

## Where a bone or a child is

`transform.position` is relative to the parent. `transform.worldPosition` and `transform.worldOrientation` are the place
in the world of any entity: a wheel under a car, or a hat or a sword that a Bone Attachment holds on a bone. The
Animator's `bonePosition(bone)` and `boneOrientation(bone)` give a bone itself, with no entity on it:

```kotlin
onUpdate { ctx, _ ->
    val hand = ctx.entity.getComponent<ScriptAnimator>()?.bonePosition("RIGHT_HAND") ?: return@onUpdate
    if (ctx.input.wasActionPressed("throw")) ctx.scene.spawn("Assets/Prefabs/Snowball.prefab", hand)
}
```

```lua
local hand = ctx.entity.getComponent("Animator").bonePosition("RIGHT_HAND") -- nil without that bone
local tip = ctx.scene.find("SwordTip").transform.worldPosition
```

```ts
const hand = ctx.entity.getComponent("Animator").bonePosition("RIGHT_HAND"); // null without that bone
const tip = ctx.scene.find("SwordTip").transform.worldPosition;
```

- A bone is called by its name in the model (`mixamorig:RightHand`; `entity.get` lists them under `bones`), or on a
  humanoid rig by `HIPS`, `CHEST`, `NECK`, `HEAD`, `LEFT_HAND`, `RIGHT_HAND`, `LEFT_FOOT`, `RIGHT_FOOT`...
- All of these are copies: writing to them moves nothing.
- Scripts run before the frame's animation, so a bone has the pose of the last frame, at the place its entity has now.
- Null means the model has no such bone, or its skeleton is not loaded yet: ask again in `onUpdate`.

## Animator and game UI (SCR-26)

These work the same in Kotlin Script, Lua and TypeScript.

- **Animator:** `getComponent<ScriptAnimator>()` / `getComponent("Animator")` on an entity with an `Animator`.
  - `setFloat(name, value)`, `setBool(name, value)` and `setTrigger(name)` set the parameters that drive its animation
    controller's transitions. A trigger stays set until a transition that uses it fires.
  - `getFloat(name)` and `getBool(name)` read them back.
  - `play(state)` asks the controller for a state: it sets that state's bool parameter and clears the one asked for
    before. Without a controller it plays the first clip whose name contains `state`.
  - `state` is the controller state playing on the base layer. `hasController` says whether a controller runs.
  - Without a controller the setters return false and the getters read 0 or false. The controller is built on the
    first frame, so a script that sets parameters in `onCreate` should check the result and set them again in
    `onUpdate`. A NaN or infinite float is refused (false).
  - `bonePosition(bone)` and `boneOrientation(bone)` say where a bone is in the world, see
    [Where a bone or a child is](#where-a-bone-or-a-child-is).
- **Audio source (SCR-77):** `getComponent<ScriptAudioSource>()` / `getComponent("AudioSource")` on an entity with an
  Audio Source. `volume` (clamped to 0..1) and `loops` read and write, `isPlaying` reads. `play()` starts the sound or
  resumes a paused one, `pause()` and `stop()` do what they say; they apply at the next audio update.
  `position` is how many seconds into the sound it is: set it to jump, or before `play()` to start there.
  `pitch` is the speed and pitch, 1 as the file and clamped to 0.1..4: an engine or a sliding runner goes up with speed.
  `fadeTo(target, seconds)` moves the volume by itself, so a fade needs no `onUpdate`. See
  [Music across a pause and a scene load](#music-across-a-pause-and-a-scene-load).
- **Material (SCR-77):** `getComponent<ScriptMaterial>()` / `getComponent("Material")` on an entity whose Render
  component has its own material (null when it draws the model's materials). `color` is an RGBA `{ x, y, z, w }` and
  `emissive` an RGB `{ x, y, z }`. In Lua and TypeScript a field write such as `color.w = 0.5` stores it, and a colour
  without `w` is opaque. In Kotlin both read a copy: assign it back to change the material.
- **Model and material files (SCR-91):** `getComponent<ScriptRenderer>()` / `getComponent("Renderer")` on an entity
  with a Render component. `setModel(path)` shows another model and `setMaterial(path)` a material file (`.skmat`) on
  all its parts; `setMaterial(null)` (Lua `nil`) goes back to the model's own materials. A path is relative to the
  project (`Assets/Models/sled.glb`), a file's GUID, or an engine file (`engine:Models/cube.obj`). See
  [Swapping models and materials](#swapping-models-and-materials-scr-91).
- **World text (SCR-68):** `getComponent<ScriptWorldText>()` / `getComponent("WorldText")` on an entity with a World
  Text, the text that stands in the 3D scene. `key` is the string-table key and `args` the strings that fill its
  placeholders (a 1-based table in Lua, an array in TypeScript); an arg written `@some.key` is that key's text. `text`
  is shown as is, only while `key` is empty, so set `key` to `""` to show a name or a number. `color` is an RGBA
  `{ x, y, z, w }`, as for a material; `w = 0` hides the text. A change shows on the next frame.
- **UI text (SCR-38):** `getComponent<ScriptUiText>()` / `getComponent("UiText")` on an entity with a UI Text.
  `key` is the string-table key, `args` the strings that fill its placeholders (a 1-based table in Lua, an array in
  TypeScript), `color` an RGBA `{ x, y, z, w }` (a field write such as `color.w = 0.5` stores it; `w` defaults to 1) and
  `visible` shows or hides the element. `outlineWidth` (canvas units, 0 = none) and `outlineColor` draw an edge around
  the letters; `shadowX`, `shadowY` (canvas units, right and down) and `shadowColor` a drop shadow. `color.w` fades both.
- **UI button label (SCR-53):** `getComponent<ScriptUiButton>()` / `getComponent("UiButton")` on an entity with a UI
  Button. `labelKey` is the label's string-table key and `labelArgs` the strings that fill its placeholders (a 1-based
  table in Lua, an array in TypeScript). An arg written `@some.key` is that key's text in the current language, so
  `hud.picked=Picked up %s` with `labelArgs = listOf("@items.sword")` reads "Picked up Sword" (`@@` starts a plain
  value beginning with `@`). The new label is drawn from the next frame.
- **UI slider:** `getComponent<ScriptUiSlider>()` / `getComponent("UiSlider")` on an entity with a UI Slider. `value` is
  clamped to `min`..`max` and rounded to `step`; `setRange(min, max)` changes the ends and returns false when `min` is
  greater than `max` or a number is not finite. `enabled = false` dims it and takes it out of the navigation. The
  player's moves (drag, click, left and right) reach `ctx.events.on("ui.value_changed")` (`ScriptUiEvents.VALUE_CHANGED`)
  as `{ entity, value }` (`ScriptUiSliderChange`); a script's own write sends nothing.
- **UI progress bar:** `getComponent<ScriptUiProgressBar>()` / `getComponent("UiProgressBar")` on an entity with a UI
  Progress Bar. `value` is how much is filled, clamped to 0..1: health, boost, loading.
- **Animation events:** `ctx.events.on("animation.event")` (`ScriptAnimationEvents.EVENT`) receives every event
  marker an animation controller's clip crosses, from every animated entity. The payload is
  `{ entity, name, state }` (`ScriptAnimationEvent`). Check `entity` to react to one character only.
- **UI clicks and focus:**
  - `ctx.events.on("ui.clicked")` (`ScriptUiEvents.CLICKED`) receives button clicks, taps and keyboard or gamepad
    confirms. The payload is `{ entity }` (`ScriptUiClick`): the button's entity, so check its `name`.
  - `ctx.events.on("ui.focus_changed")` (`ScriptUiEvents.FOCUS_CHANGED`) receives focus moves. The payload is
    `{ from, to }` (`ScriptUiFocusChange`); either one is null when no widget had or has focus.
    The focus follows the mouse too (the canvas's `pointerSelects`), so a menu that draws its own selection needs only
    this event.
  - `ctx.events.on("ui.hover_changed")` (`ScriptUiEvents.HOVER_CHANGED`) tells which widget the pointer is over, with
    the same payload. A mouse at rest still hovers its button while the keyboard or gamepad moves the focus away. A
    finger hovers only while it touches, so `to` is null once it is lifted.

Like the AI events, these are sent before the scripts' next update, and a handler that throws disables only its own
script.

```kotlin
onCreate { ctx ->
    ctx.events.on(ScriptAnimationEvents.EVENT) { e ->
        val marker = e as ScriptAnimationEvent
        if (marker.entity.id == ctx.entity.id && marker.name == "footstep") ctx.log.info("step in ${marker.state}")
    }
    ctx.events.on(ScriptUiEvents.CLICKED) { e ->
        if ((e as ScriptUiClick).entity.name == "PlayButton") ctx.scene.load("Level1")
    }
}
onUpdate { ctx, _ ->
    val animator = ctx.entity.getComponent<ScriptAnimator>() ?: return@onUpdate
    animator.setFloat("speed", ctx.input.action("move_forward"))
    if (ctx.input.wasActionPressed("jump")) animator.setTrigger("jump")
}
```

```lua
function onCreate(ctx)
  ctx.events.on("ui.focus_changed", function(e)
    if e.to then ctx.log.info("focus on " .. e.to.name) end
  end)
end
function onUpdate(ctx, dt)
  local animator = ctx.entity.getComponent("Animator")
  if animator then animator.setBool("crouch", ctx.input.isActionDown("crouch")) end
end
```

## Ragdolls, particles, follow camera and mounts (SCR-44)

These work the same in Kotlin Script, Lua and TypeScript (Lua calls functions with a dot: `ragdoll.goLimp()`).

- **Ragdoll:** `getComponent<ScriptRagdoll>()` / `getComponent("Ragdoll")` on an entity with a Ragdoll.
  - `goLimp()` lets physics drive the bones (`RAGDOLL`); `power()` goes limp with joint motors reaching for the
    animation pose (`POWERED`, plain limp on a physics backend without motors); `recover()` gives the bones back to the
    animation (`ANIMATED`). Each returns false when the ragdoll is already in that state.
  - `recover()` stands the character up at the entity's own position, not where the bones fell: teleport its body
    first (`getComponent<ScriptRigidBody>()?.teleport(...)`) to get up where it landed.
  - `state`, `limp` and `bonesBuilt` (the bones are built on the first physics step of Play) read it.
- **Particle emitter:** `getComponent<ScriptParticleEmitter>()` / `getComponent("ParticleEmitter")`.
  - `burst(count)` spawns `count` particles at once on the next particle update, without starting or restarting
    emission: a snow puff or sparks from an emitter set to Play On Start off and Emission Rate 0. It is capped by the
    emitter's Max Particles.
  - `play()` starts from the beginning (its own Burst Count, then its rate), `stop()` stops emitting and lets the live
    particles finish, `clear()` removes them. `isPlaying`, `particleCount` and `emissionRate` (writable) read it.
  - One emitter serves every variant: set `startColor`, `endColor` (RGBA, 0 to 1), `startSize`, `endSize` (m),
    `speedMin`, `speedMax` (m/s), `endSpeedScale`, `lifetimeMin`, `lifetimeMax` (s) and `gravity` (m/s2), then
    `burst(count)`. They have the limits of Properties: a color is kept within 0 to 1, a number that is not finite is
    ignored.
  - `lit = true` lights the particles with the sun, the sky and nearby lights, so dust and smoke darken at night.
    `false` (the default) keeps their own colors, right for fire and sparks.
  - `litBrightness` multiplies that light. At 1 (the default) white particles are as bright as white ground, so they do
    not show on it; at 2, snow powder stands out on sunlit snow and still darkens at night. It has no effect while `lit`
    is false.
  - Colors, sizes, `gravity`, `endSpeedScale`, `lit` and `litBrightness` belong to the emitter, so the live particles
    change with it. Two colors in the air at once need two emitters. Speeds and lifetimes count for new particles only. A burst spawns on
    the next particle update, so two bursts in one frame share the last values set.
- **Clouds:** `ctx.scene.clouds`, the Cloud Layer of the scene's root; null when it has none.
  - `transitionTo("CLOUDY", 20)` eases the clouds to a weather preset over 20 seconds of game time: `CLEAR_DAY`,
    `CLOUDY`, `FOGGY`, `SUNSET` or `NO_FOG` (which leaves them as they are). `applyPreset("FOGGY")` does it at once.
  - `transitionTo(coverage, density, seconds)` eases only the coverage (0 to 1) and the density (0 to 2).
  - A transition starts from the clouds of now and the last call wins, so call it once, not every frame. `coverage`,
    `density` and `transitioning` read where it stands.
  - An unknown preset or a number that is not finite changes nothing: false, with a warning in the console.
  - Only the clouds change. The sky colour, the fog and the wind stay as the scene's environment has them.
- **Follow camera:** `getComponent<ScriptFollowCamera>()` / `getComponent("FollowCamera")` on the camera.
  - `shake(amount)` adds 0 to 1 of shake trauma (0.2 a bump, 0.5 a crash, 1 an explosion); `trauma` is what is left.
  - `target` is the entity it follows, looked up by name (give targets unique names). Setting it eases the camera over
    to the new target. `distance` is the orbit distance, eased over the same way.
  - `yawOffset` turns the camera round its target, in degrees, + to the right: 180 looks back at it from the front, 0 is
    its usual place. It turns at once; change it a little per frame to swing round. A character steered relative to the
    camera is steered by the turned view.
  - `fov` is the vertical field of view in degrees (1 to 170), the scene's until a script sets it. A field of view the
    player picked in the options still counts: it widens or narrows by as much as `fov` does the scene's.
  - `currentFov` (read-only) is the field of view the camera has now, with the widening of `speedFov` and the player's
    choice. The camera moves after the scripts, so a script reads the last frame's.
  - `speedFov` widens the view by that many degrees when the target moves at `speedFovAt` m/s, on top of `fov`. The
    engine eases it, so set it once. The speed is the horizontal velocity of the target's physics body: a target that a
    script moves by its position, or whose body is kinematic, widens nothing. For such a target, set `fov` yourself.
  - `lookAhead` (seconds) turns the view into corners by at most `lookAheadMax` degrees
    and goes by the body's turn rate in the same way, and `maxTrail` is how far the camera may fall behind a fast target (m). 0 turns each of them off.
  - `fov` and `yawOffset` last until Play stops. The others are the camera's own settings in Properties.
- **Mount rider:** `getComponent<ScriptMountRider>()` / `getComponent("MountRider")` on the rider.
  - `mount()` gets on at the next gameplay update, snapped onto the mount whatever the distance (a carried mount is
    thrown down under the feet); `dismount()` gets off and leaves the mount where it is. Both return false when there
    is nothing to do (already riding, no mount in the scene, not riding, MountRider disabled).
  - `mounted` changes after that update. `carried`, `mountObject` (the board or sled entity) and `distance` read it.
  - On a player skater, a `mount()` or `dismount()` made in the same frame as the player's mount button press wins: the
    press is ignored for that frame.
  - A request made while the skater swims is lost: the skate controller does not run in water. Check `mounted` once the
    skater is out of the water and call it again.
  - An AI or cutscene skater (no enabled Player Controller, or its skate controller disabled) gets on or off the same
    way, through the mount system.

```kotlin
onCollisionEnter { ctx, hit ->
    if (hit.impulse < 400f) return@onCollisionEnter
    ctx.entity.getComponent<ScriptMountRider>()?.dismount()
    ctx.entity.getComponent<ScriptRagdoll>()?.goLimp()
    ctx.scene.find("SnowPuff")?.getComponent<ScriptParticleEmitter>()?.burst(40)
    ctx.scene.find("Camera")?.getComponent<ScriptFollowCamera>()?.shake(0.5f)
    ctx.state["crashedAt"] = ctx.time.elapsed
}
onUpdate { ctx, _ ->
    val crashedAt = ctx.state["crashedAt"] as? Float ?: return@onUpdate
    if (ctx.time.elapsed - crashedAt < 2f) return@onUpdate
    ctx.entity.getComponent<ScriptRagdoll>()?.recover()
    ctx.entity.getComponent<ScriptMountRider>()?.mount()
    ctx.state.remove("crashedAt")
}
```

```lua
function onUpdate(ctx, dt)
  if ctx.input.wasActionPressed("crash") then
    ctx.entity.getComponent("Ragdoll").goLimp()
    ctx.scene.find("Camera").getComponent("FollowCamera").shake(0.5)
  end
end
```

A small and a big crate breaking, from one emitter:

```lua
function onCreate(ctx)
  ctx.events.on("crate.broken", function(big)
    local puff = ctx.scene.find("Puff").getComponent("ParticleEmitter")
    puff.startColor = big and { x = 1, y = 0.3, z = 0.1 } or { x = 0.7, y = 0.5, z = 0.3 }
    puff.startSize = big and 0.6 or 0.2
    puff.speedMax = big and 6 or 2
    puff.burst(30)
  end)
end
```

A chase camera that looks back while `look.back` is held (an action of the project's input actions) and widens the view
up to 60 m/s, on the camera object:

```kotlin
onCreate { ctx ->
    val cam = ctx.entity.getComponent<ScriptFollowCamera>() ?: return@onCreate
    cam.speedFov = 13f
    cam.speedFovAt = 60f
}
onUpdate { ctx, _ ->
    val cam = ctx.entity.getComponent<ScriptFollowCamera>() ?: return@onUpdate
    cam.yawOffset = if (ctx.input.isActionDown("look.back")) 180f else 0f
}
```

```lua
function onCreate(ctx)
  local cam = ctx.entity.getComponent("FollowCamera")
  cam.speedFov = 13
  cam.speedFovAt = 60
end
function onUpdate(ctx, dt)
  local cam = ctx.entity.getComponent("FollowCamera")
  cam.yawOffset = ctx.input.isActionDown("look.back") and 180 or 0
end
```

```ts
export function onCreate(ctx: any) {
  const cam = ctx.entity.getComponent("FollowCamera");
  cam.speedFov = 13;
  cam.speedFovAt = 60;
}
export function onUpdate(ctx: any, dt: number) {
  const cam = ctx.entity.getComponent("FollowCamera");
  cam.yawOffset = ctx.input.isActionDown("look.back") ? 180 : 0;
}
```

## Menus, settings and saved state (SCR-40)

A main menu sets the volume and language, starts or continues the game, and quits. Values the game must find again
(coins, the player's position) go in `ctx.saves.data`; read them back after `ctx.saves.load` or on `saves.loaded`
(the pause menu's Load sends it too).

```kotlin
onCreate { ctx ->
    ctx.events.on("ui.clicked") { click ->
        when ((click as ScriptUiClick).entity.name) {
            "VolumeDown" -> ctx.game.masterVolume -= 0.1f
            "French" -> ctx.game.setLanguage("fr")
            "Continue" -> if (ctx.saves.load("slot1")) ctx.scene.load("Level1")
            "Quit" -> ctx.game.quit()
        }
    }
}
```

```kotlin
// In the level: save the coins and the player's position, and put the player back after a load.
onCreate { ctx ->
    ctx.events.on("saves.loaded") {
        (ctx.saves.data["at"] as? Vector3f)?.let { ctx.entity.getComponent<ScriptRigidBody>()?.teleport(it) }
    }
}
onUpdate { ctx, _ ->
    if (ctx.input.wasActionPressed("save")) {
        ctx.saves.data["at"] = Vector3f(ctx.entity.transform.position)
        ctx.saves.save("slot1")
    }
}
```

```lua
function onUpdate(ctx, dt)
  if ctx.input.wasActionPressed("save") then
    ctx.saves.set("coins", (ctx.saves.get("coins") or 0) + 1)
    ctx.saves.save("slot1")
  end
  if ctx.input.wasActionPressed("quit") then ctx.game.quit() end
end
```

## Music across a pause and a scene load

- While the game is paused, sources on the Music and UI buses go on and the others stop, then resume where they were.
  Music plays at half its volume meanwhile. The source's `whenPaused` (`AUTO`, `HOLD`, `PLAY`) and `pausedVolume` (0 to
  1, 1 = not lowered) change that.
- A paused game runs no `onUpdate`, but event handlers run (`game.pause_requested`, button clicks), and a source that
  goes on can be started, stopped and faded (`fadeTo`) from them.
- `keepAcrossScenes` on a source lets its sound go on when another scene loads or the scene restarts. In the new scene,
  the source with `keepAcrossScenes` and the same sound takes it over when it plays (`playOnAwake` or `play()`), with its
  own volume, and nothing is heard of the load. If none does in the first half second, the sound fades out.
- Before `play()`, `position` tells whether a song is there to take over: above 0, go on at full volume; 0, fade in.
- To go on with a song later instead, store its `position` in `ctx.saves.data` and set it before `play()`. This is quick
  for OGG files; other streamed files are read up to there first.

```kotlin
onCreate { ctx ->
    val song = ctx.entity.getComponent(ScriptAudioSource::class) ?: return@onCreate
    if (song.position == 0f) {
        song.volume = 0f
        song.fadeTo(0.8f, 1f)
    }
    song.play()
}
```

## Player settings: volume, frame rate, display (SCR-69)

`ctx.game.masterVolume`, `ctx.game.frameRate` and `ctx.game.fullscreen` are the settings of the pause menu's Volume,
Frame rate and Display rows. A script and the pause menu read and write the same values in `game.settings.json`, so
a change made in one shows in the other, and the next run starts with it.

| Member | Values |
|---|---|
| `masterVolume` | 0 to 1 |
| `musicVolume`, `effectsVolume`, `uiVolume` | 0 to 1, on top of the project's mix (Audio Mixer): 1, the default, is the mix as it is |
| `frameRate` | One of `frameRates`: `project` (the project's own limit, the default), `30`, `60`, `120`, `144`, `uncapped`. Text, not a number; another value is ignored with a warning |
| `fullscreen` | `true` for fullscreen, `false` for a window |

- `effectsVolume` is the Sound Effects bus: the sources on it, and the sounds the engine plays itself (footsteps,
  rolling, sliding and landing on a surface, water, vehicles, weapons, breaking). The pause menu has a row for the
  master volume only; it lowers every bus.
- An exported game applies them all at once. Before the player chooses, `fullscreen` is the project's setting.
- Editor Play plays the volume, but has no game window and keeps the editor's own frame rate: `frameRate` and
  `fullscreen` are only saved, and `fullscreen` is false until chosen. The export starts players with the frame rate and
  display saved in editor Play, as with the pause menu's options.
- Headless runs (`skate run`, `scene.run`) have no audio or window, but keep every value a script or the pause menu sets
  and read it back until the CLI or MCP session ends. From the project's `game.settings.json` they take
  only the hidden pause menu rows, never its saved values, and they never write it, as their saves stay out of the
  player's folder. A test that needs a known value sets it first.
- Each change is written to disk and is the player's choice from then on: set `masterVolume` when the player changes
  it, not every frame to fade the sound.

```kotlin
onCreate { ctx ->
    ctx.events.on("ui.clicked") { click ->
        val game = ctx.game
        when ((click as ScriptUiClick).entity.name) {
            "VolumeUp" -> game.masterVolume += 0.1f
            "MusicDown" -> game.musicVolume -= 0.1f
            "EffectsDown" -> game.effectsVolume -= 0.1f
            "FrameRate" -> game.frameRate = game.frameRates[(game.frameRates.indexOf(game.frameRate) + 1) % game.frameRates.size]
            "Display" -> game.fullscreen = !game.fullscreen
        }
    }
}
```

```lua
function onCreate(ctx)
  ctx.game.frameRate = "60"
  ctx.game.fullscreen = not ctx.game.fullscreen
end
```

## Rebinding controls (INP-40)

`ctx.controls` is what a game's own Controls menu needs. The project's bindings (Key Bindings window) are the defaults.
What the player changes applies at once, shows at once in `{action:<id>}` texts, and is saved with the player's settings
(`bindings` in `game.settings.json`), so the next run starts with it. It never changes the project: after editor Play,
Key Bindings shows the project's bindings again, and an export does not ship the bindings you tried in Play.

- `actions` lists every action, the engine's too (`project` is true for the project's own), and `action(id)` gives one:
  `id`, `name` (for the player), `context`, `category`, `changed` and `bindings`. A binding has a `code` for scripts, a
  `name` for the player ("Left Shift", "Left Stick Up", or "Left Stick" when the action reads the whole stick), a `device` (`"keyboard"`, the mouse too, or `"gamepad"`) and
  a `scale`, -1 for the opposite direction (A on a sideways move). They are copies: read them again after a change.
- Codes are `key.space`, `key.f`, `key.left_shift`, `mouse.left`, `pad.a`, `pad.dpad_up`, `axis.lt`, `axis.left_x.pos`
  (left stick right) and `axis.left_y.neg` (left stick up). An input without a name uses its number: `key.161`.
- `listen(device, timeout, onDone)` waits for the next press on `"any"` device, the `"keyboard"` or the `"gamepad"`, and
  gives it to `onDone`, in a paused game too. Until that press is let go, actions, menus, key reads and text inputs do
  not see it. A key already held when it starts, such as the Enter that chose the button, does not count.
- **Escape** and gamepad **Start** (and Android's Back) always cancel, whatever the device: `onDone` gets null. So does
  `cancel()`, a `timeout` above 0 (seconds), and another `listen`. These two inputs can therefore only be bound with
  `rebind(action, "key.escape")`. F11 is not taken: it switches fullscreen in exported games.
- `rebind(action, code)` replaces the action's first binding on the same device, so a new key leaves the gamepad
  button alone. For an action with several keys, such as the two directions of a move, pass the `slot`: the position in
  `bindings`, from 0 in every language. The new input keeps the direction of the one it replaces.
- `onConflict` decides when another action of the same context uses the input: `"reject"` (default: nothing changes
  and it returns false), `"swap"` (the other action gets the old one in the same slot), `"unbind"` (the other action loses it) or
  `"share"` (both keep it). `conflicts(action, code)` names those actions first, for a message. The engine's own actions
  count: a game that does not use them can pass `"share"`.
- **The action itself already has the input in another slot**: `rebind` changes nothing and returns false, with `"share"`
  and `"unbind"` too. `conflicts` names only other actions: look for the code in `action(id).bindings` to tell the
  player that this action has it already. Only `"swap"` accepts it: the two
  slots trade their inputs, and each keeps its direction. No other binding is lost or moves to another slot. Binding a
  slot to the input it already has returns true.
- `add(action, code, onConflict, scale)` gives the action one more binding, at the end of `bindings`. `scale` is 1 by
  default; pass -1 for the opposite direction, such as a second "left" key of a sideways move. `onConflict` is as for
  `rebind`, but `"swap"` has no old input to give and acts as `"unbind"`. An input the action already has is refused
  (false) whatever `onConflict` is.
- `remove(action, slot)` takes that binding away; the slots after it move up by one. An action can end up without any
  binding. It returns false when there is no such slot. `add` and `remove` are kept for the next run, like `rebind`.
- `reset(action)` and `resetAll()` give the project's bindings back.
- To test a Controls menu headless, an input timeline presses the same codes: `{"frame": 20, "code": "key.t", "tap": true}`
  (docs/scenarios.md, "Raw keys and buttons").

Kotlin, with a button named `RebindJump`:

```kotlin
onCreate { ctx ->
    ctx.events.on("ui.clicked") { click ->
        if ((click as ScriptUiClick).entity.name != "RebindJump") return@on
        ctx.controls.listen(timeout = 5f) { pressed ->
            if (pressed != null && !ctx.controls.rebind("jump", pressed.code)) {
                ctx.log.info("Used by ${ctx.controls.conflicts("jump", pressed.code)}")
            }
        }
    }
}
```

Lua and TypeScript leave out what they do not need before the callback:

```lua
function onCreate(ctx)
  ctx.controls.listen("gamepad", function(pressed)
    if pressed then ctx.controls.rebind("jump", pressed.code, "swap") end
  end)
end
```

```ts
export function onCreate(ctx: any) {
  ctx.controls.listen("any", 5, (pressed: any) => {
    if (pressed) ctx.controls.rebind("jump", pressed.code, "swap");
  });
}
```

A second key for "left", and the first binding taken away (the calls are the same in the three languages):

```lua
ctx.controls.add("cb.steer", "key.j", "reject", -1)
ctx.controls.remove("cb.steer", 0)
```

## Replays and videos (SCR-67)

`ctx.replay` gives a game its own replay button: it opens the Replay screen of the pause menu, or exports a clip to a
video without any screen. The scene records when its root has a **Replay** component, which keeps the last `seconds`
of play (60 by default); its `camera` films what a script exports.

- `isAvailable`: there is something to replay. `canExport`: this platform makes videos. Hide or grey out your button
  with them. Headless runs open the screen but have `canExport` false.
- `open()` opens the Replay screen after the frame. Closing it resumes the game, or shows the pause menu again when
  that was open. False when there is nothing to replay or a video is being exported.
- `export` takes a `preset` (`share`: 1080p at 30 fps, `smooth`: 1080p at 60 fps, `small`: 720p at 30 fps), and `start`
  and `end` in seconds of the recording: `seconds` is the present, so the last ten seconds start at
  `ctx.replay.seconds - 10`. Both are limited to what is recorded; at least half a second must lie between them.
  `hud = true` draws the game's UI into the video as it looks during the export, a progress text included.
- `cancel()` stops the export a script started and deletes its file. False when none runs.

**The game stands still while a replay shows or is exported**, then resumes where it was. Scripts get no `onUpdate`,
but their events (`ui.clicked`, `game.pause_requested`) and the callbacks of `export` still run, so a progress text and
a Cancel button work. An object a script moves or hides meanwhile goes back when the game resumes: act on the result in
`onDone`, which runs after that.

`onProgress` gets 0 to 1 and the stage (`preparing`, `sound`, `picture`, `saving`) each frame. `onDone` always runs,
once, with `ok`, `code`, and for a saved video its `name` (to show the player) and `uri`:

| `code` | Meaning |
|---|---|
| `saved` | The video is in the player's videos folder (the only one with `ok` true) |
| `no_replay` | The scene has no Replay component, or nothing is recorded yet |
| `unsupported` | This platform, or this run, makes no videos |
| `busy` | Another export runs, or the Replay screen is open |
| `invalid_preset` | Not one of `presets` |
| `invalid_clip` | Less than half a second between `start` and `end` |
| `not_enough_space` | The disk cannot hold it: `neededMegabytes`, `freeMegabytes` |
| `disk_full` | The disk filled up while writing |
| `cancelled` | Cancelled, or the player left the scene |
| `failed` | Anything else; the console says what |

Kotlin, with the buttons `SaveHighlight` and `CancelVideo` and a UI text `Status`. The keys are the game's own strings,
such as `video.progress=Saving: %s %%` and `video.saved=Saved as %s`:

```kotlin
onCreate { ctx ->
    fun status(key: String, arg: String = "") {
        val text = ctx.scene.find("Status")?.getComponent<ScriptUiText>() ?: return
        text.key = key
        text.args = listOf(arg)
    }
    ctx.events.on("ui.clicked") { click ->
        when ((click as ScriptUiClick).entity.name) {
            "CancelVideo" -> ctx.replay.cancel()
            "SaveHighlight" -> ctx.replay.export(
                start = ctx.replay.seconds - 10f,
                onProgress = { progress, _ -> status("video.progress", "${(progress * 100).toInt()}") },
            ) { video -> if (video.ok) status("video.saved", video.name) else status("video.${video.code}") }
        }
    }
}
```

Lua and TypeScript pass the options as one table or object, which may be left out:

```lua
function onUpdate(ctx, dt)
  if ctx.input.wasActionPressed("highlight") then
    ctx.replay.export({start = ctx.replay.seconds - 10, preset = "small"}, function(video)
      ctx.log.info(video.ok and video.name or video.code)
    end)
  end
  if ctx.input.wasActionPressed("replay") then ctx.replay.open() end
end
```

```typescript
export function onUpdate(ctx: any, dt: number) {
  if (!ctx.input.wasActionPressed("highlight")) return;
  ctx.replay.export({ start: ctx.replay.seconds - 10, hud: true }, (video: any) =>
    ctx.log.info(video.ok ? video.name : video.code));
}
```

`end` is a keyword in Lua: write `["end"] = 12`.

## Leaderboards (SCR-46)

Declare each board in Project Settings > Online (id, sort order, score bounds) and run `skate online sync-boards`.
One board per level and mode is a naming convention (`bluebird.timetrial`). Show "Local" when `online` is false: the
service did not answer and the list comes from this computer. The optional arguments may be left out before the
callback in every language.

```kotlin
onUpdate { ctx, _ ->
    if (ctx.input.wasActionPressed("finish")) {
        val timeMs = (ctx.time.elapsed * 1000).toInt()
        ctx.leaderboards.submit("bluebird.timetrial", timeMs) { r ->
            if (r.ok) ctx.log.info("Rank ${r.rank}${if (r.improved) " (new best)" else ""}")
            ctx.leaderboards.aroundMe("bluebird.timetrial") { page ->
                val title = if (page.online) "Online" else "Local"
                page.entries.forEach { e -> ctx.log.info("$title ${e.rank}. ${e.name} ${e.score}${if (e.isMe) " <" else ""}") }
            }
        }
    }
}
```

```lua
function onCreate(ctx)
  ctx.leaderboards.top("bluebird.timetrial", 5, function(page)
    for i, e in ipairs(page.entries) do ctx.log.info(e.rank .. ". " .. e.name .. " " .. e.score) end
  end)
  ctx.leaderboards.submit("bluebird.timetrial", 61250, {20100, 41000}, function(r) ctx.log.info("rank " .. r.rank) end)
end
```

```typescript
export function onCreate(ctx: any) {
  ctx.leaderboards.setName("Ada", (ok: boolean) => ctx.log.info(ok ? "named" : "name refused"));
  ctx.leaderboards.top("bluebird.timetrial", (page: any) =>
    page.entries.forEach((e: any) => ctx.log.info(`${e.rank}. ${e.name} ${e.score}`)));
}
```

### Testing leaderboards in headless runs (SCR-55)

`scene.run`, `skate run --scene` and `skate test` run the same `ctx.leaderboards` as Play, with three differences
that make a run repeatable:

- **Never the live service.** A headless run answers from a local board kept in the run's temporary folder: it starts
  empty on every run, each scenario of `skate test` included, and never touches the player's own identity or scores.
  Its answers have `online = false`.
- **A test service on request.** Set `SKATE_ONLINE_URL` to a service you run yourself, and the run talks to it with
  the project's game id and boards instead. A test double is a small HTTP server that speaks the `/v1` routes of
  `docs/online-service.md` that the leaderboards use (`POST /v1/installs`, `PUT /v1/installs/me/name`,
  `GET /v1/games/<game>/boards`, `POST .../boards/<board>/scores`, `GET .../boards/<board>/top` and `.../around`),
  keeps everything in memory and can seed rival scores. Start it before the run and stop it after:

  ```bash
  python3 Tools/fake_online.py 8765 fake.log seed &
  SKATE_ONLINE_URL=http://localhost:8765 skate test .
  ```

- **Answers on the next frame.** A headless run waits for the answers of the scripts' leaderboard calls before each
  frame's scripts run (at most 10 s; the local board answers when the service is slower, as in the game). A callback
  therefore runs the frame after its call, however fast the run goes, and a scenario can check its result at a fixed
  frame. In Play and the exported game the answer comes when the service sends it.

A game test logs the board it got (`ctx.log.info("PASS board " + page.entries.size)`) and the scenario checks that
line, or checks the UI text the callback wrote (`Leaderboard: loading...` replaced by the rows).

## Online games (SCR-47)

`ctx.net` is the game's online session (docs/design/NET-22.md §3). The host hosts, players join by code or by address
(`joinAddress("203.0.113.5")`, UDP 27015 by default), and every game gets the same events on `ctx.events`:
`net.hosted`, `net.connected`, `net.failed {cause, reason}`, `net.disconnected {cause, reason}`, `net.code {code}`,
`net.playerJoined {id}`, `net.playerLeft {id, reason}`, `net.playerChanged {id}`, `net.shared {key}`,
`net.sceneReady` and `net.inviteAccepted {id, joined}`. An accepted Steam invite joins at once when the game is offline
(`joined` true). In a game it only reports, and the script may `leave()` then `joinLobby(id)`. A game started from a
Steam invite joins its lobby by itself.

- **Causes**: `cause` is a stable code to compare, `reason` its text for the player: `hostUnreachable`, `codeNotFound`,
  `versionMismatch`, `serverFull`, `notAccepting`, `serviceUnavailable`, `serviceRefused`, `rateLimited`,
  `lobbyFailed`, `hostLeft`, `connectionLost`, `sceneTimeout` and `refused` (`NetCause`). `net.code` carries both when
  a hosted game got no code (`code` null). `ctx.net.failureCause` keeps the last cause and `ctx.net.failure` its reason,
  for a script that polls; both are null after a clean `leave()`.
- **Player name**: the `name` option of `host`, `join`, `joinAddress`, `joinGame` and `joinLobby`
  (`ctx.net.join(code, mapOf("name" to "Ada"))`), else the player's leaderboard name
  (`ctx.leaderboards.setName(name)`, applied at the next host or join), which starts as a neutral `Player-7KQ2`. Steam
  runs use the Steam name. The engine never sends the computer's user name.
- **Shared match state** `ctx.net.shared`: the host writes and every player reads (phase, countdown, standings). A
  client's writes are refused. Assign a new list or map to change one.
- **Messages** `send(name, payload, to)` and `on(name) { from, payload -> }`: reliable and ordered. A client sends to
  the host only. The host sends to one player, or to everyone (itself included) when `to` is null.
- **Per-player input** `ctx.net.input(id)`: on the host, each player's actions listed in the project's net actions;
  `input(localPlayer.id)` is `ctx.input`.
- **Spawning** `ctx.net.spawn(prefab, owner, position, rotation)` (host): the prefab appears for everyone, owned by
  `owner`. `isMine(entity)` tells the owner's game apart (offline always true).
- **Replicated fields**: a project script declares which fields of its component replicate,
  `hooks.component("Racer", mapOf("lap" to 0, "alive" to true), replicated = listOf("lap", "alive"))` (Lua and
  TypeScript: a list as the third argument). On entities with a NetworkIdentity, the host's values reach every player
  (the owner's, with owner authority), only when they change and also for late joiners.

Values sent over the network are null, booleans, numbers, text, vectors (sent as `{x, y, z}` maps) and lists or
string-keyed maps of those, at most 1000 bytes each. In Lua, `ctx.net.shared` is a live table that cannot be
iterated. In TypeScript, payloads and event data are plain objects.

```kotlin
onCreate { ctx ->
    ctx.events.on("net.playerJoined") { p ->
        val id = ((p as Map<*, *>)["id"] as Number).toInt()
        ctx.net.spawn("Prefabs/racer.prefab", owner = id)
        if (ctx.net.players.size == 2) ctx.net.shared["phase"] = "countdown"
    }
    ctx.net.on("throw") { from, payload -> ctx.net.send("hit", mapOf("by" to from, "at" to payload)) }
    ctx.net.host(mapOf("maxPlayers" to 4, "visibility" to "code"))
}
onUpdate { ctx, _ ->
    ctx.net.players.forEach { p -> if (ctx.net.input(p.id)?.wasActionPressed("cb.throw") == true) ctx.log.info("${p.name} threw") }
}
```

```lua
function onCreate(ctx)
  ctx.events.on("net.connected", function() ctx.net.send("hello", { team = "red" }) end)
  ctx.events.on("net.shared", function(p)
    if p.key == "phase" then ctx.log.info("phase " .. ctx.net.shared.phase) end
  end)
  ctx.net.joinAddress("192.168.1.20", { name = "Ada" })
end
```

```typescript
export function onCreate(ctx: any) {
  ctx.net.on("hit", (from: number, p: any) => ctx.log.info(`hit by ${p.by}`));
  ctx.events.on("net.failed", (e: any) => ctx.log.warn(`could not join (${e.cause}): ${e.reason}`));
  ctx.net.join("K7Q2XD", { name: "Ada" });
}
```

## Stats and quests

`ctx.stats` and `ctx.quests` have the same names, defaults and results in Kotlin, Lua and TypeScript. In
`addModifier`, `source` (default empty) and `duration` (default 0: until removed) may be left out; so may the `amount`
of `report` (default 1). `op` is `"add"`, `"percentAdd"` or `"multiply"`. A buff that stacks is a `ScriptStatModifier`
in Kotlin, and a table (Lua) or an object (TypeScript) with the same fields: `stat`, `op`, `amount`, and optionally
`duration`, `stackKey` and `maxStacks`. In Lua and TypeScript `stats.of` needs an entity: check what `scene.find`
returned first. `onChanged` and `onCompleted` handlers run before a script update and are removed with the script.

These examples give the player a strength buff per pickup, up to 3, and count the pickup for a quest:

```kotlin
onCreate { ctx ->
    ctx.stats.onChanged { stat, old, new -> ctx.log.info("$stat $old -> $new") }
    ctx.quests.onCompleted { id -> ctx.log.info("completed $id") }
    ctx.quests.start("stars")
}

onTriggerEnter { ctx, _ ->
    ctx.stats.addModifier(ScriptStatModifier("strength", "add", 1f, duration = 5f, stackKey = "star", maxStacks = 3))
    ctx.quests.report("stars", "collect")
}
```

```lua
function onCreate(ctx)
  ctx.stats.onChanged(function(stat, old, new) ctx.log.info(stat .. " " .. old .. " -> " .. new) end)
  ctx.quests.onCompleted(function(id) ctx.log.info("completed " .. id) end)
  ctx.quests.start("stars")
end

function onTriggerEnter(ctx, other)
  ctx.stats.addModifier({ stat = "strength", op = "add", amount = 1, duration = 5, stackKey = "star", maxStacks = 3 })
  ctx.quests.report("stars", "collect")
end
```

```typescript
export function onCreate(ctx: any) {
  ctx.stats.onChanged((stat: string, old: number, now: number) => ctx.log.info(`${stat} ${old} -> ${now}`));
  ctx.quests.onCompleted((id: string) => ctx.log.info(`completed ${id}`));
  ctx.quests.start("stars");
}

export function onTriggerEnter(ctx: any, other: any) {
  ctx.stats.addModifier({ stat: "strength", op: "add", amount: 1, duration: 5, stackKey: "star", maxStacks: 3 });
  ctx.quests.report("stars", "collect");
}
```

`rewards(id)` lists what a quest gives, each with `kind`, `id` and `amount`, as the Quests window saves them: a list in
Kotlin, a 1-based table in Lua, an array in TypeScript. The engine pays the kinds `xp` and `skillPoints` by itself; any
other kind is yours to pay, in one script only, or the player gets it twice. This one pays the kind `currency`, whose
`id` names the currency:

```kotlin
onCreate { ctx ->
    ctx.quests.onCompleted { quest ->
        ctx.quests.rewards(quest).filter { it.kind == "currency" }.forEach { ctx.currency.add(it.id, it.amount.toLong()) }
    }
}
```

```lua
function onCreate(ctx)
  ctx.quests.onCompleted(function(quest)
    for _, reward in ipairs(ctx.quests.rewards(quest)) do
      if reward.kind == "currency" then ctx.currency.add(reward.id, reward.amount) end
    end
  end)
end
```

```typescript
export function onCreate(ctx: any) {
  ctx.quests.onCompleted((quest: string) => {
    for (const reward of ctx.quests.rewards(quest)) {
      if (reward.kind === "currency") ctx.currency.add(reward.id, reward.amount);
    }
  });
}
```

## Skills

`ctx.skills` has the same names, defaults and results in Kotlin, Lua and TypeScript. The game's skills are declared in
`Assets/Data/game.skills`, and an entity has them through its **Skills** component. Progress belongs to the profile that
component names, so two entities with the same profile share it. A blank profile is the entity's own progress, which is
not saved.

- **Refusals:** `canUnlock` and `canActivate` return an empty string when allowed, else the reason (`ScriptSkillRefusals`
  in Kotlin). `unlock`, `refund`, `respec` and `activate` return false, with no change, when refused.

  | Reason | From | Means |
  |---|---|---|
  | `no_skills` | both | The entity has no Skills component |
  | `unknown` | both | The skills asset has no such skill |
  | `max_rank`, `excluded`, `locked_by_skill`, `level`, `quest`, `points` | `canUnlock` | At its last rank, excluded by an unlocked skill, or missing a required skill, level, quest or enough points |
  | `passive`, `locked`, `cooldown`, `cost` | `canActivate` | Not an active skill, no rank yet, still cooling down, or not enough of the stat it costs |

- `respec()` clears every tree. `grant` gives a rank for free and without checks; `refund` and `respec` never take it back.
- `activate` does what a slot's action does: it takes the cost, starts the cooldown and adds the timed bonuses. The
  effect itself (the dash, the fireball) is yours, in `onActivated`, which also hears the skills used with a slot.
- `setSlot("skill.slot1", "dash")` puts a skill on an input action. An empty skill removes that choice, and the slot
  goes back to the one the component gives it.
- The component's starting skills are given on its first update, so `onCreate` may still read rank 0.
- Handlers run before a script update and are removed with the script. `onUnlocked` and `onLevelUp` receive what happens
  to the entity's profile, `onActivated` only the skills this entity uses.

`ctx.events.on` also receives every skill event, from any entity. `skill` is the skill's id:

| Event | Payload |
|---|---|
| `skill.unlocked` | `profile`, `skill`, `rank` |
| `skill.refunded` | `profile`, `skill`, `rank` (what is left), `points` (what came back) |
| `skill.xp.gained` | `profile`, `amount` |
| `skill.level.up` | `profile`, `level`, `points` |
| `skill.activated` | `owner` (the entity), `skill`, `rank` |
| `skill.ready` | `profile`, `skill`: its cooldown ended |

These examples unlock a dash as soon as it can be, and push the player when it is used:

```kotlin
onCreate { ctx ->
    ctx.skills.onLevelUp { level, points -> ctx.log.info("level $level, $points more points") }
    ctx.skills.onActivated { skill, rank ->
        val body = ctx.entity.getComponent<ScriptRigidBody>()
        if (skill == "dash") body?.linearVelocity = Vector3f(0f, 0f, -5f * rank)
    }
}

onTriggerEnter { ctx, _ ->
    ctx.skills.addXp(50)
    if (!ctx.skills.unlock("dash")) ctx.log.info("no dash yet: ${ctx.skills.canUnlock("dash")}")
}
```

```lua
function onCreate(ctx)
  ctx.skills.onLevelUp(function(level, points) ctx.log.info("level " .. level .. ", " .. points .. " more points") end)
  ctx.skills.onActivated(function(skill, rank)
    local body = ctx.entity.getComponent("RigidBody")
    if skill == "dash" and body then body.linearVelocity = { x = 0, y = 0, z = -5 * rank } end
  end)
end

function onTriggerEnter(ctx, other)
  ctx.skills.addXp(50)
  if not ctx.skills.unlock("dash") then ctx.log.info("no dash yet: " .. ctx.skills.canUnlock("dash")) end
end
```

```typescript
export function onCreate(ctx: any) {
  ctx.skills.onLevelUp((level: number, points: number) => ctx.log.info(`level ${level}, ${points} more points`));
  ctx.skills.onActivated((skill: string, rank: number) => {
    const body = ctx.entity.getComponent("RigidBody");
    if (skill === "dash" && body) body.linearVelocity = { x: 0, y: 0, z: -5 * rank };
  });
}

export function onTriggerEnter(ctx: any, other: any) {
  ctx.skills.addXp(50);
  if (!ctx.skills.unlock("dash")) ctx.log.info(`no dash yet: ${ctx.skills.canUnlock("dash")}`);
}
```

## Gameplay events

`ctx.events.on` also receives the engine's own gameplay events, by name: `inventory.added`, `gameplay.hit`,
`gameplay.died`, `weapon.hit`, `currency.changed`, `shop.purchased`, `quest.completed`, `trick.completed` and the
others. The payload has the same fields in every language: a map in Kotlin, a table in Lua and a plain object in
TypeScript, at every depth. Entities in it are script entities (`e.target.name`), vectors are copies, and lists are
1-based tables in Lua and arrays in TypeScript. In Kotlin the AI events have their own types instead of a map
(`ScriptAiStateChange`, `ScriptAiTargetSpotted`).

```typescript
export function onCreate(ctx: any) {
  ctx.events.on("weapon.hit", (e: any) => ctx.log.info(`${e.weaponId} hit ${e.target.name} for ${e.damage}`));
  ctx.events.on("shop.purchased", (e: any) => ctx.log.info(`${e.itemId} cost ${JSON.stringify(e.cost)}`));
}
```

## Currency, shops, achievements and weapons

`ctx.currency`, `ctx.shop`, `ctx.achievements` and `ctx.weapons` have the same names, defaults and results in Kotlin,
Lua and TypeScript. These may be left out: the `quantity` of `buy` and `sell` (1), the `amount` of `report` (1), the
`ammo` rounds of `give` (0), the `hold` of `fire` (false) and the `weapon` of `ammo` (the one in hand).

- A cost is a map in Kotlin, a table in Lua and an object in TypeScript: currency id to amount.
- Amounts are whole numbers; Lua and TypeScript drop a fraction. In Kotlin, balances are `Long`.
- `weapons.active` is empty without a weapon in hand. `weapons.ammo()` gives `magazine` and `reserve`; `reserve` is -1
  for a weapon with no ammo item. `fire`, `reload`, `detonate` and `switchTo` act on the next update.
- `weapons.detonate()` sets off every remote charge (C4) the script's own entity has out, whatever weapon is in hand. It
  does nothing without one.
- `achievements.goal(id)` is the goal set in the Achievements window: read it instead of writing the number in a script.
- Handlers run before a script update and are removed with the script. `onFired` and `onHit` receive only the shots of
  the script's own entity.

These examples sell a pistol for 5 coins and count the hits it lands for an achievement:

```kotlin
onCreate { ctx ->
    ctx.currency.onChanged { id, old, new -> ctx.log.info("$id $old -> $new") }
    ctx.shop.onPurchased { _, item, _ -> if (item == "pistol") ctx.weapons.give("pistol", 24) }
    ctx.weapons.onHit { weapon, target, damage ->
        ctx.log.info("$weapon hit ${target.name} for $damage")
        ctx.achievements.report("hits")
    }
    ctx.achievements.onUnlocked { id -> ctx.log.info("unlocked $id") }
}

onTriggerEnter { ctx, _ ->
    if (ctx.currency.canAfford(mapOf("coins" to 5))) ctx.shop.buy("armory", "pistol")
}
```

```lua
function onCreate(ctx)
  ctx.currency.onChanged(function(id, old, new) ctx.log.info(id .. " " .. old .. " -> " .. new) end)
  ctx.shop.onPurchased(function(shop, item, quantity)
    if item == "pistol" then ctx.weapons.give("pistol", 24) end
  end)
  ctx.weapons.onHit(function(weapon, target, damage)
    ctx.log.info(weapon .. " hit " .. target.name .. " for " .. damage)
    ctx.achievements.report("hits")
  end)
  ctx.achievements.onUnlocked(function(id) ctx.log.info("unlocked " .. id) end)
end

function onTriggerEnter(ctx, other)
  if ctx.currency.canAfford({ coins = 5 }) then ctx.shop.buy("armory", "pistol") end
end
```

```typescript
export function onCreate(ctx: any) {
  ctx.currency.onChanged((id: string, old: number, now: number) => ctx.log.info(`${id} ${old} -> ${now}`));
  ctx.shop.onPurchased((shop: string, item: string, quantity: number) => {
    if (item === "pistol") ctx.weapons.give("pistol", 24);
  });
  ctx.weapons.onHit((weapon: string, target: any, damage: number) => {
    ctx.log.info(`${weapon} hit ${target.name} for ${damage}`);
    ctx.achievements.report("hits");
  });
  ctx.achievements.onUnlocked((id: string) => ctx.log.info(`unlocked ${id}`));
}

export function onTriggerEnter(ctx: any, other: any) {
  if (ctx.currency.canAfford({ coins: 5 })) ctx.shop.buy("armory", "pistol");
}
```

## Built-in stats (GPL-120)

The engine reads these stats of an object's Stats component as multipliers. Declare one with base 1 to opt in, then
change it with a modifier, for example `ctx.stats.addModifier("moveSpeed", "percentAdd", 0.2, "boots", 0)` for 20% more
speed. An object that does not declare the stat behaves as if it were 1.

| Stat | Effect |
|---|---|
| `moveSpeed` | On-foot speed: walking, running and crouching. The walk and run clips play faster or slower to match. Riding a skateboard is not affected |
| `jumpHeight` | Height of an on-foot jump (`Locomotion`'s Jump Height times the stat) |
| `attackDamage` | Damage of the character's attacks and weapons: melee, area and ranged attacks, bullets, projectiles, their blasts and the fires they leave. It is read when the shot is fired. An `AttackRequest` that game code publishes itself keeps the damage it gives |
| `maxHealth` | Max Health of the object's `Health` component. Its share of health stays the same: 50 of 100 becomes 75 of 150 |

Use them in offline play only: stats are not replicated, so in an online game the host and the players would disagree
on the speed, the damage or the health.

## Exported games (SCR-19)

The export compiles every packed `.kts` script to classes (`skate/scripts/` in `game.bin`: one jar per script source and an index keyed by the source's SHA-256), so the game runs Kotlin scripts without the Kotlin compiler. That is what Android needs (TLG-12), and desktop games use it too. The editor still compiles at run time and hot reloads. An exported game whose script has no precompiled class (an export made before SCR-19) compiles it at run time on desktop. A script that does not compile at export is logged as a warning and fails the same way in the game. Lua scripts are packed as source and interpreted. TypeScript and JavaScript scripts cannot run on Android: the Android export stops with a message naming them (`androidUnsupportedScripts`).

## API reference

Every script API type and member. Kotlin calls them directly; TypeScript and Lua use the same names.

<!-- Generated below by ScriptingApiDocTest from the script API (ApiIndex): do not edit. -->

Scripts reach the engine through `ctx` (`ScriptContext`).

## `ScriptContext`

| Member | Signature | Description |
|--------|-----------|-------------|
| `achievements` | `val achievements: ScriptAchievements` | The game's achievements: report, unlock, progress, goal, isUnlocked, onUnlocked. |
| `controls` | `val controls: ScriptControls` | The actions and their bindings, for players to rebind: actions, listen, conflicts, rebind, add, remove, reset. |
| `currency` | `val currency: ScriptCurrency` | The player's wallet: balance, add, spend, canAfford, onChanged. |
| `entity` | `val entity: ScriptEntity` | The entity this script is attached to. |
| `events` | `val events: ScriptEvents` | String-keyed event bus shared by all scripts. |
| `game` | `val game: ScriptGame` | The game's saved player settings, pause and quitting: masterVolume, musicVolume, effectsVolume, uiVolume, frameRate, fullscreen, language, paused, quit. |
| `input` | `val input: ScriptInput` | Keyboard, mouse and named-action input. |
| `leaderboards` | `val leaderboards: ScriptLeaderboards` | Online leaderboards (local board when offline): submit, top, aroundMe, setName; isOnline, name. |
| `log` | `val log: ScriptLog` | Writes to the editor console (Engine tab). |
| `navigation` | `val navigation: ScriptNavigation` | Paths over the scene's baked navigation: findPath, nearestWalkable, isWalkable. |
| `net` | `val net: ScriptNet` | The online session: host, join, players, shared state, messages, per-player input, spawning; offline one local host. |
| `physics` | `val physics: ScriptPhysics` | Physics queries such as gravity and raycasts. |
| `properties` | `val properties: Map<String, String>` | Inspector-exposed string values stored on the script component. |
| `quests` | `val quests: ScriptQuests` | The game's quests: start, report, complete, fail, state, progress, rewards, onCompleted. |
| `random` | `val random: ScriptRandom` | Seeded random numbers: this script's own stream; same seed, same values every Play. |
| `reloadCount` | `val reloadCount: Int` | How many times this script was hot reloaded; 0 on first creation. |
| `replay` | `val replay: ScriptReplay` | The scene's replay: isAvailable, canExport, seconds, open its screen, export a clip to a video, cancel. |
| `saves` | `val saves: ScriptSaves` | Save slots of the running game: save, load, exists, slots, delete; data, the values kept in a save. |
| `scene` | `val scene: ScriptScene` | Find other entities in the running scene. |
| `shop` | `val shop: ScriptShop` | The game's shops, trading with this entity's inventory: buy, sell, stock, onPurchased. |
| `skills` | `val skills: ScriptSkills` | The skills of this entity: level, points, rank, unlock, refund, activate, addXp, onUnlocked, onActivated. |
| `state` | `val state: MutableMap<String, Any?>` | Values that survive hot reloads of this script instance. |
| `stats` | `val stats: ScriptStats` | The attributes of this entity: get, base, setBase, addModifier, removeBySource, onChanged. |
| `time` | `val time: ScriptTime` | Frame timing. |
| `weapons` | `val weapons: ScriptWeapons` | The weapons this entity carries: give, fire, reload, detonate, switchTo, ammo, onFired, onHit. |

## `Map`

| Member | Signature | Description |
|--------|-----------|-------------|
| `get` | `operator fun get(key: String): Any?` | Value for the key, or null. |
| `containsKey` | `fun containsKey(key: String): Boolean` | True when the key exists. |

## `MutableMap`

| Member | Signature | Description |
|--------|-----------|-------------|
| `get` | `operator fun get(key: String): Any?` | Value for the key, or null. |
| `containsKey` | `fun containsKey(key: String): Boolean` | True when the key exists. |
| `put` | `fun put(key: String, value: Any?): Any?` | Stores a value under the key. |

## `ScriptAchievements`

| Member | Signature | Description |
|--------|-----------|-------------|
| `goal` | `fun goal(id: String): Int` | The progress that unlocks the achievement; 0 for an unknown one. |
| `isUnlocked` | `fun isUnlocked(id: String): Boolean` | True once the achievement is unlocked. |
| `onUnlocked` | `fun onUnlocked(handler: (id: String) -> Unit): Unit` | Calls the handler with the id of each achievement unlocked, before a script update; removed with the script. |
| `progress` | `fun progress(id: String): Int` | The achievement's progress, from 0 to its goal. |
| `report` | `fun report(id: String, amount: Int): Unit` | Adds an amount (default 1) to an achievement's progress; reaching its goal unlocks it. Unknown ids are logged once. |
| `unlock` | `fun unlock(id: String): Unit` | Unlocks the achievement at once; unlocking twice does nothing. |

## `ScriptAction`

| Member | Signature | Description |
|--------|-----------|-------------|
| `axes` | `val axes: List<Int>` | Gamepad axes bound by default. |
| `buttons` | `val buttons: List<Int>` | Gamepad buttons bound by default. |
| `id` | `val id: String` | The action id. |
| `keys` | `val keys: List<Int>` | GLFW key codes bound by default. |

## `ScriptAi`

| Member | Signature | Description |
|--------|-----------|-------------|
| `alert` | `fun alert(target: ScriptEntity): Boolean` | Makes the entity the AI's target on its next update. |
| `faction` | `var faction: String` | The AI's side; it fights other factions (the player's is "player"). |
| `forceState` | `fun forceState(state: String): Boolean` | Enters a state by name on the next update; false for an unknown name or DEAD. |
| `lastKnownPosition` | `val lastKnownPosition: Vector3f` | Where the AI last knew its target to be. |
| `seesTarget` | `val seesTarget: Boolean` | True while the AI sees its target. |
| `state` | `val state: String` | IDLE, PATROL, ALERT, INVESTIGATE, CHASE, ATTACK, FLEE or DEAD. |
| `stateTime` | `val stateTime: Float` | Seconds in the current state. |
| `target` | `val target: ScriptEntity?` | Entity the AI is after, or null. |

## `ScriptAiStateChange`

| Member | Signature | Description |
|--------|-----------|-------------|
| `entity` | `val entity: ScriptEntity` | The AI that changed state (event ai.state_changed). |
| `from` | `val from: String` | The state it left. |
| `to` | `val to: String` | The state it entered. |

## `ScriptAiTargetSpotted`

| Member | Signature | Description |
|--------|-----------|-------------|
| `entity` | `val entity: ScriptEntity` | The AI that noticed a target (event ai.target_spotted). |
| `target` | `val target: ScriptEntity` | The entity it noticed. |

## `ScriptAnimationEvent`

| Member | Signature | Description |
|--------|-----------|-------------|
| `entity` | `val entity: ScriptEntity` | The animated entity (event animation.event). |
| `name` | `val name: String` | Name of the event marker crossed (e.g. footstep). |
| `state` | `val state: String` | Controller state whose clip holds the marker. |

## `ScriptAnimator`

| Member | Signature | Description |
|--------|-----------|-------------|
| `boneOrientation` | `fun boneOrientation(bone: String): Quaternionfc?` | The rotation of a bone in the world as a quaternion, like bonePosition. |
| `bonePosition` | `fun bonePosition(bone: String): Vector3f?` | Where a bone is in the world, in the pose of the last frame (a copy): its name in the model, or a humanoid name such as HEAD or LEFT_HAND; null when the model has no such bone or no skeleton yet. |
| `getBool` | `fun getBool(name: String): Boolean` | Value of a bool parameter; false when unset or without a controller. |
| `getFloat` | `fun getFloat(name: String): Float` | Value of a float parameter; 0 when unset or without a controller. |
| `hasController` | `val hasController: Boolean` | True once the Animator runs an animation controller, so parameters have an effect. |
| `play` | `fun play(state: String): Unit` | Asks the controller for a state (sets its bool parameter); without one, plays the clip whose name contains it. |
| `setBool` | `fun setBool(name: String, value: Boolean): Boolean` | Sets a bool parameter of the controller; false without a controller. |
| `setFloat` | `fun setFloat(name: String, value: Float): Boolean` | Sets a float parameter of the controller; false without a controller or for NaN or infinite values. |
| `setTrigger` | `fun setTrigger(name: String): Boolean` | Sets a trigger, kept until a transition that uses it fires; false without a controller. |
| `state` | `val state: String` | Controller state playing on the base layer (the one being left during a crossfade); empty without a controller. |

## `ScriptAudioSource`

| Member | Signature | Description |
|--------|-----------|-------------|
| `fadeTo` | `fun fadeTo(target: Float, seconds: Float): Unit` | Moves volume evenly to target (0 to 1) in seconds; setting volume ends it. |
| `isPlaying` | `val isPlaying: Boolean` | True while the clip plays (false when stopped or paused). |
| `loops` | `var loops: Boolean` | True to restart the clip when it ends. |
| `pause` | `fun pause(): Unit` | Pauses playback; play() resumes it. |
| `pitch` | `var pitch: Float` | Speed and pitch: 1 as the file, 2 an octave up and twice as fast; clamped to [0.1, 4]. |
| `play` | `fun play(): Unit` | Plays the clip from the start, or resumes it when paused. |
| `position` | `var position: Float` | Seconds into the clip; set it to jump, or before play() to start there. |
| `stop` | `fun stop(): Unit` | Stops playback and rewinds to the start. |
| `volume` | `var volume: Float` | Playback volume, clamped to [0, 1]. |

## `ScriptBinding`

| Member | Signature | Description |
|--------|-----------|-------------|
| `code` | `val code: String` | What rebind takes: key.space, mouse.left, pad.a, axis.rt, axis.left_y.neg. |
| `device` | `val device: String` | keyboard (the mouse too) or gamepad. |
| `name` | `val name: String` | Its name for the player, in the current language. |
| `scale` | `val scale: Float` | What it gives the action: 1, or -1 for the opposite direction. |

## `ScriptBreak`

| Member | Signature | Description |
|--------|-----------|-------------|
| `attacker` | `val attacker: ScriptEntity?` | Who fired the shot or set off the blast, or the object the prop hit; null when nobody is known. |
| `impulse` | `val impulse: Float` | Strength of the impact that broke it, in newton-seconds; 0 for damage. |
| `point` | `val point: Vector3f` | World-space point of the hit that broke it. |
| `surface` | `val surface: String` | The surface of its Destructible (wood, glass, ...). |
| `target` | `val target: ScriptEntity` | The prop that broke (event physics.fractured); it may have left the scene, or stay hidden with its remains. |

## `ScriptCharacter`

| Member | Signature | Description |
|--------|-----------|-------------|
| `grounded` | `val grounded: Boolean` | True on the ground, on foot or riding; false in the air, in a traversal move and while swimming. The event character.grounded tells when it changes. |
| `posture` | `val posture: String` | STAND, CROUCH, CRAWL, SLIDE or BALANCE on foot, else STAND. The event character.posture tells when it changes. |
| `swim` | `val swim: String` | NONE out of the water, else TREAD, SURFACE_SWIM, DIVE, UNDER_IDLE, UNDER_SWIM, SURFACING or DIVE_IN. The event character.swim tells when it changes. |
| `traversal` | `val traversal: String` | The traversal move: NONE, VAULT, GRAB, HANG, SHIMMY, CLIMB_UP, DROP, STEP_UP, WALL_CLIMB, LADDER, WALL_RUN, POLE, BARS, SWING, WALL_RUN_SIDE, JUMP_BACK, HOP or GET_DOWN. The event character.traversal tells when it changes. |

## `ScriptClouds`

| Member | Signature | Description |
|--------|-----------|-------------|
| `applyPreset` | `fun applyPreset(preset: String): Boolean` | The clouds of CLEAR_DAY, CLOUDY, FOGGY, SUNSET or NO_FOG (no change), at once; false (warned) if unknown. |
| `coverage` | `val coverage: Float` | How much of the sky is covered, 0 to 1; the value on the way during a transition. |
| `density` | `val density: Float` | How thick the clouds are, 0 to 2; the value on the way during a transition. |
| `transitionTo` | `fun transitionTo(preset: String, seconds: Float): Boolean` | Eases the clouds to a preset, or to a coverage and density, over seconds of game time; false (warned) for bad input. |
| `transitionTo` | `fun transitionTo(coverage: Float, density: Float, seconds: Float): Boolean` | Eases the clouds to a preset, or to a coverage and density, over seconds of game time; false (warned) for bad input. |
| `transitioning` | `val transitioning: Boolean` | True while a transitionTo is under way. |

## `ScriptCollision`

| Member | Signature | Description |
|--------|-----------|-------------|
| `impulse` | `val impulse: Float` | Strength of the hit: closing speed times reduced mass; 0 for a resting touch. |
| `normal` | `val normal: Vector3f` | World-space contact normal, pointing away from other. |
| `other` | `val other: ScriptEntity` | The entity it hit. |
| `point` | `val point: Vector3f` | World-space contact point. |
| `self` | `val self: ScriptEntity` | The entity this report is for (event physics.collision, onCollisionEnter). |

## `ScriptContact`

| Member | Signature | Description |
|--------|-----------|-------------|
| `other` | `val other: ScriptEntity` | The other entity. |
| `self` | `val self: ScriptEntity` | The entity this report is for; for trigger events, the trigger. |

## `ScriptControl`

| Member | Signature | Description |
|--------|-----------|-------------|
| `bindings` | `val bindings: List<ScriptBinding>` | Its bindings; the position in the list is rebind's slot. |
| `category` | `val category: String` | The action's group, for a menu. |
| `changed` | `val changed: Boolean` | True when the player changed its bindings. |
| `context` | `val context: String` | The input context the action belongs to. |
| `id` | `val id: String` | The action id. |
| `name` | `val name: String` | The action's name for the player, in the current language when it is translated. |
| `project` | `val project: Boolean` | True for an action of the project, false for one the engine defines. |

## `ScriptControls`

| Member | Signature | Description |
|--------|-----------|-------------|
| `action` | `fun action(id: String): ScriptControl?` | The action with that id; null when there is none. |
| `actions` | `val actions: List<ScriptControl>` | Every action, the engine's and the project's, with its current bindings. |
| `add` | `fun add(action: String, binding: String, onConflict: String, scale: Float): Boolean` | Gives the action one more binding, kept for the next run. scale -1 is the opposite direction. False when refused, as an input the action already has always is. |
| `cancel` | `fun cancel(): Unit` | Stops waiting for a press. |
| `conflicts` | `fun conflicts(action: String, binding: String): List<String>` | The other actions of the same context that use the binding. |
| `listen` | `fun listen(device: String, timeout: Float, onDone: (ScriptBinding?) -> Unit): Boolean` | Gives the next press on the device (any, keyboard or gamepad) to onDone; it triggers nothing else. Escape, gamepad Start, cancel and the timeout (seconds, 0: none) give null. |
| `listening` | `val listening: Boolean` | True while a script waits for a press. |
| `rebind` | `fun rebind(action: String, binding: String, onConflict: String, slot: Int): Boolean` | Binds the action to a binding code, in place of its binding on the same device or of the slot (0-based). onConflict: reject, swap, unbind or share. Kept for the next run; false when refused. An input the action has in another slot is refused, except with swap: the two slots trade. |
| `remove` | `fun remove(action: String, slot: Int): Boolean` | Takes the binding of the slot (0-based) from the action, kept for the next run; false when there is none. |
| `reset` | `fun reset(action: String): Boolean` | Gives the action the project's bindings back; false for an unknown action. |
| `resetAll` | `fun resetAll(): Unit` | Gives every action the project's bindings back. |

## `ScriptCurrency`

| Member | Signature | Description |
|--------|-----------|-------------|
| `add` | `fun add(id: String, amount: Long): Long` | Adds to a currency, limited by its maximum; returns the amount added. |
| `balance` | `fun balance(id: String): Long` | The balance of a currency; 0 for an unknown one. |
| `canAfford` | `fun canAfford(cost: Map<String, Number>): Boolean` | Whether the wallet holds every amount of the cost (currency id to amount). |
| `onChanged` | `fun onChanged(handler: (currency: String, old: Long, new: Long) -> Unit): Unit` | Calls the handler with the currency, its old and new balance, before a script update; removed with the script. |
| `spend` | `fun spend(id: String, amount: Long): Boolean` | Takes an amount of a currency; false, with no change, when the balance is short. |

## `ScriptDestructible`

| Member | Signature | Description |
|--------|-----------|-------------|
| `broken` | `val broken: Boolean` | True once the prop broke, in this run or in the save it was loaded from. The event physics.fractured tells when. |

## `ScriptDrivingPath`

| Member | Signature | Description |
|--------|-----------|-------------|
| `directionAt` | `fun directionAt(distance: Float): Vector3f?` | The way the path goes at distance, level and one metre long; null with too few points. |
| `distanceAt` | `fun distanceAt(position: Vector3f): Float?` | Metres along the path of the place nearest to position; null with too few points. |
| `length` | `val length: Float` | Metres from the first point to the last, or once round a loop; 0 with too few points. |
| `pointAt` | `fun pointAt(distance: Float, offset: Float): Vector3f?` | The point at distance, offset (default 0) metres to the right of the line. A loop comes round again: -8 is 8 m before its first point. Null with too few points. |

## `ScriptEntity`

| Member | Signature | Description |
|--------|-----------|-------------|
| `active` | `var active: Boolean` | False disables the entity: systems skip it (its scripts stop, and start again when active) and it and its children are not drawn and leave physics. Active again, bodies return at their Transform, at rest or with a velocity set meanwhile. |
| `children` | `val children: List<ScriptEntity>` | The entities directly under this one, in hierarchy order; empty without children. |
| `component` | `fun component(name: String): Any?` | Looks a component facade up by name (e.g. "RigidBody", "Ragdoll", "ParticleEmitter", "FollowCamera", "MountRider"); null when absent. |
| `data` | `fun data(type: String): MutableMap<String, Any?>?` | Fields of a script component (e.g. data("Coin")["value"]), live and typed; null when the entity lacks it. |
| `getComponent` | `fun <T : Any> getComponent(type: KClass<T>): T?` | Returns a whitelisted component facade (e.g. RigidBody) or null when the entity lacks it. |
| `hasComponent` | `fun hasComponent(type: KClass<*>): Boolean` | True when the entity has the given component. |
| `id` | `val id: Int` | Unique id of the entity. |
| `name` | `var name: String` | Entity name (editable). |
| `parent` | `val parent: ScriptEntity?` | The entity this one hangs under; null at the top of the scene. |
| `setParent` | `fun setParent(parent: ScriptEntity?, keepWorldPosition: Boolean): Boolean` | Moves the entity under parent (null: the top of the scene), keeping its world position unless keepWorldPosition is false; false for a cycle or an entity outside the scene. |
| `transform` | `val transform: ScriptTransform` | The entity's transform. |
| `visible` | `var visible: Boolean` | False hides the entity and its children; it keeps running. |

## `ScriptEvents`

| Member | Signature | Description |
|--------|-----------|-------------|
| `emit` | `fun emit(name: String, payload: Any?): Unit` | Raises a custom event with an optional payload. |
| `on` | `fun on(name: String, handler: (Any?) -> Unit): Unit` | Subscribes to a custom event; removed when the script is destroyed. |
| `publishNoise` | `fun publishNoise(position: Vector3f, loudness: Float): Unit` | Makes a noise at a position that AIs hear within loudness (m) times their hearing range. |

## `ScriptFollowCamera`

| Member | Signature | Description |
|--------|-----------|-------------|
| `currentFov` | `val currentFov: Float` | Vertical field of view (degrees) the camera has now: fov with speedFov's widening and the player's choice; read-only. |
| `distance` | `var distance: Float` | Orbit distance from the target (m); negative, NaN or infinite values are ignored. |
| `fov` | `var fov: Float` | Vertical field of view (degrees, 1 to 170) before speedFov; one the player picked in the options widens or narrows by as much. |
| `lookAhead` | `var lookAhead: Float` | The view turns into a corner, to where the target heads in this many seconds; 0 = off. |
| `lookAheadMax` | `var lookAheadMax: Float` | Most degrees the view turns for lookAhead, 0 to 45. |
| `maxTrail` | `var maxTrail: Float` | Farthest the camera falls behind a fast target, beyond distance (m); 0 = no limit. |
| `shake` | `fun shake(amount: Float): Boolean` | Adds 0..1 shake trauma (0.2 a bump, 0.5 a crash, 1 an explosion), capped at 1; false for a non-positive amount. |
| `speedFov` | `var speedFov: Float` | Degrees the view widens by when the target's body moves at speedFovAt; 0 = off. A target moved by position widens nothing. |
| `speedFovAt` | `var speedFovAt: Float` | Target speed (m/s) at which the whole speedFov is reached. |
| `target` | `var target: ScriptEntity?` | Entity it follows (by name; give it a unique one), or null; setting it eases over to the new target. |
| `trauma` | `val trauma: Float` | Shake left to play, 0 to 1; decays over time. |
| `yawOffset` | `var yawOffset: Float` | Degrees the camera is turned round its target, + to the right: 180 looks back, 0 is its usual place. |

## `ScriptGame`

| Member | Signature | Description |
|--------|-----------|-------------|
| `effectsVolume` | `var effectsVolume: Float` | As musicVolume, for the Sound Effects bus: its sources and the engine's own sounds (steps, landings). |
| `frameRate` | `var frameRate: String` | The player's frame rate limit, one of frameRates (the pause menu's row); applied now and saved. |
| `frameRates` | `val frameRates: List<String>` | The values frameRate takes: project, 30, 60, 120, 144, uncapped. |
| `fullscreen` | `var fullscreen: Boolean` | Fullscreen (true) or window (false), saved; an exported game switches now, editor Play only keeps it. |
| `language` | `val language: String` | Language of the game's UI text, e.g. en or fr. |
| `masterVolume` | `var masterVolume: Float` | Volume of everything the game plays, 0 to 1 (the pause menu's slider); clamped, NaN ignored, saved. |
| `musicVolume` | `var musicVolume: Float` | The player's volume of the Music bus, 0 to 1 on top of the project's mix; clamped, NaN ignored, saved. |
| `paused` | `var paused: Boolean` | Freezes (true) or resumes (false) the game; scripts then get events, not onUpdate. Never freezes online. |
| `quit` | `fun quit(): Boolean` | Quits after this frame like the pause menu's Quit (game closes, Play stops); false when unavailable. |
| `setLanguage` | `fun setLanguage(language: String): Boolean` | Switches the UI text to a language (en, fr, pt-BR) now and for the next runs; false for a bad code. |
| `uiVolume` | `var uiVolume: Float` | As musicVolume, for the UI bus. |

## `ScriptHealth`

| Member | Signature | Description |
|--------|-----------|-------------|
| `current` | `val current: Float` | Current health (read only). |
| `dead` | `val dead: Boolean` | True once current health reached 0. |
| `max` | `val max: Float` | Maximum health (read only). |

## `ScriptHooks`

| Member | Signature | Description |
|--------|-----------|-------------|
| `action` | `fun action(id: String, keys: List<Int>, buttons: List<Int>, axes: List<Int>): ScriptAction` | Builds an action for actionPreset from key codes, gamepad buttons and gamepad axes. |
| `actionPreset` | `fun actionPreset(id: String, actions: List<ScriptAction>): Boolean` | Registers input actions under a preset id; actions the project already defines keep their bindings. |
| `component` | `fun component(type: String, fields: Map<String, Any?>, replicated: List<String>): Boolean` | Registers a data-only component type (script:Name) whose fields and types come from the defaults map; replicated fields sync online. |
| `itemSet` | `fun itemSet(id: String, paths: List<String>): Boolean` | Registers an item set: item definition files by project-relative path. |
| `on` | `fun on(event: String, handler: (Any?) -> Unit): Unit` | Calls the handler with the payload of each engine or project event of that name. |
| `option` | `fun option(id: String, values: List<String>, default: String, labelKey: String, onChange: (String) -> Unit): Boolean` | Registers a pause menu option cycling through values; onChange gets the chosen value. |
| `system` | `fun system(name: String, requires: List<String>, phase: String, update: (ScriptSystemContext, Float) -> Unit): Boolean` | Registers a system run each frame (update, fixedUpdate or lateUpdate) with the entities having every required component. |

## `ScriptInput`

| Member | Signature | Description |
|--------|-----------|-------------|
| `action` | `fun action(name: String): Float` | Value of a named input action in [-1, 1]; 0 when unknown. |
| `isActionDown` | `fun isActionDown(name: String): Boolean` | True while the named action is held. |
| `isConnected` | `val isConnected: Boolean` | On a player(n) view: true while that player's gamepad is connected. ctx.input itself always is. |
| `isKeyDown` | `fun isKeyDown(key: Int): Boolean` | True while the key (GLFW key code) is held. |
| `isKeyPressed` | `fun isKeyPressed(key: Int): Boolean` | True on the frame the key was pressed. |
| `isKeyReleased` | `fun isKeyReleased(key: Int): Boolean` | True on the frame the key was released. |
| `isMouseButtonDown` | `fun isMouseButtonDown(button: Int): Boolean` | True while the mouse button is held. |
| `player` | `fun player(index: Int): ScriptInput` | Local player n's input, 0-based (0 = first gamepad): same reads, from that player's gamepad only; keys and mouse always false. |
| `playerCount` | `val playerCount: Int` | Local players whose gamepad is connected. |
| `popContext` | `fun popContext(handle: Int): Boolean` | Pops a context pushed by this script; false when already popped. |
| `pushContext` | `fun pushContext(context: String, priority: Int, blocking: String): Int` | Pushes an input context: (id) with the project's priority and blocking, or (id, priority, "none"\|"consume"\|"all"); returns a handle. Popped when the script is destroyed or reloaded. |
| `pushContext` | `fun pushContext(context: String): Int` | Pushes an input context: (id) with the project's priority and blocking, or (id, priority, "none"\|"consume"\|"all"); returns a handle. Popped when the script is destroyed or reloaded. |
| `wasActionPressed` | `fun wasActionPressed(name: String): Boolean` | True on the frame the named action was pressed. |

## `ScriptLeaderboardEntry`

| Member | Signature | Description |
|--------|-----------|-------------|
| `details` | `val details: List<Int>` | The values submitted with the score (splits, laps). |
| `isMe` | `val isMe: Boolean` | True for this player's own entry. |
| `name` | `val name: String` | The player's display name. |
| `rank` | `val rank: Int` | Rank on the board, 1 for the best. |
| `score` | `val score: Int` | The score, in the board's unit (points, milliseconds). |

## `ScriptLeaderboardResult`

| Member | Signature | Description |
|--------|-----------|-------------|
| `entries` | `val entries: List<ScriptLeaderboardEntry>` | The rows, best first. |
| `online` | `val online: Boolean` | False when the local board answered: label the list "Local". |

## `ScriptLeaderboardSubmit`

| Member | Signature | Description |
|--------|-----------|-------------|
| `improved` | `val improved: Boolean` | True when the score beat the player's previous best. |
| `ok` | `val ok: Boolean` | False when the score was refused (undeclared board, out of bounds). |
| `online` | `val online: Boolean` | False when the score was kept locally, to be sent when the service answers. |
| `rank` | `val rank: Int` | The player's rank on the board (the local board when offline). |

## `ScriptLeaderboards`

| Member | Signature | Description |
|--------|-----------|-------------|
| `aroundMe` | `fun aroundMe(board: String, range: Int, onResult: (ScriptLeaderboardResult) -> Unit): Unit` | The player's entry with up to range entries above and below (0 to 25, default 4), to the callback. |
| `isOnline` | `val isOnline: Boolean` | False while the service is unreachable or not configured; the local board answers. |
| `name` | `val name: String` | The player's display name on the boards. |
| `setName` | `fun setName(name: String, onDone: (Boolean) -> Unit): Unit` | Changes the player's display name; the callback gets false when it is refused. |
| `submit` | `fun submit(board: String, score: Int, details: List<Int>, onDone: (ScriptLeaderboardSubmit) -> Unit): Unit` | Submits a score (and up to 8 details) on a declared board; the callback gets ok, online, rank, improved. |
| `top` | `fun top(board: String, count: Int, onResult: (ScriptLeaderboardResult) -> Unit): Unit` | The best entries of a board (count 1 to 100, default 10), to the callback. |

## `ScriptLog`

| Member | Signature | Description |
|--------|-----------|-------------|
| `error` | `fun error(message: String): Unit` | Logs an error. |
| `info` | `fun info(message: String): Unit` | Logs an informational message. |
| `warn` | `fun warn(message: String): Unit` | Logs a warning. |

## `ScriptMaterial`

| Member | Signature | Description |
|--------|-----------|-------------|
| `color` | `var color: Vector4f` | Base color, RGBA in [0, 1]; reads a copy, assign to change it. |
| `emissive` | `var emissive: Vector3f` | Emissive color, RGB (black = no glow); reads a copy, assign to change it. |

## `ScriptMountRider`

| Member | Signature | Description |
|--------|-----------|-------------|
| `carried` | `val carried: Boolean` | True while the mount is recalled and carried in hand. |
| `dismount` | `fun dismount(): Boolean` | Gets off at the next gameplay update, leaving the mount where it is; false when not riding or MountRider disabled. |
| `distance` | `val distance: Float` | Distance to the mount (m) as of the last gameplay update; NaN without a mount. |
| `mount` | `fun mount(): Boolean` | Gets on at the next gameplay update, snapped onto the mount whatever the distance; false when riding, no mount or MountRider disabled. |
| `mountObject` | `val mountObject: ScriptEntity?` | The mount (board, sled) in the scene, or null when the scene has none by that name. |
| `mounted` | `val mounted: Boolean` | True while riding; mount() and dismount() show here after the next gameplay update. |

## `ScriptNavAgent`

| Member | Signature | Description |
|--------|-----------|-------------|
| `arrived` | `val arrived: Boolean` | True once the agent stands at its destination. |
| `destination` | `var destination: Vector3f?` | Where the agent walks to, or null; setting it stops following a target, null stops it. |
| `remainingDistance` | `val remainingDistance: Float` | Walking distance left along the path (m). |
| `run` | `var run: Boolean` | Runs instead of walking (character agents). |
| `setDestination` | `fun setDestination(position: Vector3f, run: Boolean): Boolean` | Sends the agent to a position (running when run is true); false for NaN or infinite input. |
| `speed` | `var speed: Float` | Speed of a kinematic agent (m/s). |
| `status` | `val status: String` | IDLE, PLANNING, MOVING, ARRIVED, UNREACHABLE or NO_NAVIGATION. |
| `stop` | `fun stop(): Unit` | Stops the agent and forgets its destination and target. |
| `target` | `var target: ScriptEntity?` | Entity the agent follows, or null; setting it replaces the destination. |

## `ScriptNavPath`

| Member | Signature | Description |
|--------|-----------|-------------|
| `complete` | `val complete: Boolean` | True when the path reaches its goal. |
| `length` | `val length: Float` | Walking length along the points (m). |
| `points` | `val points: List<Vector3f>` | Corner points of the path, start first. |
| `status` | `val status: String` | COMPLETE, PARTIAL (ends at the reachable point nearest the goal) or FAILED (no points). |

## `ScriptNavigation`

| Member | Signature | Description |
|--------|-----------|-------------|
| `findPath` | `fun findPath(from: Vector3f, to: Vector3f): ScriptNavPath` | Path from one point to another over the baked floor (searched now); no points when off the floor. |
| `isWalkable` | `fun isWalkable(position: Vector3f): Boolean` | True when the position stands on walkable floor. |
| `nearestWalkable` | `fun nearestWalkable(position: Vector3f, maxDistance: Float): Vector3f?` | Walkable point nearest a position within maxDistance (default 2 m), or null. |

## `ScriptNet`

| Member | Signature | Description |
|--------|-----------|-------------|
| `acceptingPlayers` | `var acceptingPlayers: Boolean` | Host: false refuses new players. |
| `addresses` | `val addresses: List<String>` | Host: the local and public addresses players can join by. |
| `code` | `val code: String?` | The hosted game's join code, null when there is none. |
| `despawn` | `fun despawn(entity: ScriptEntity): Boolean` | Host or offline: removes the entity for everyone. |
| `failure` | `val failure: String?` | Why the last join failed or the game ended; null after a clean leave. |
| `failureCause` | `val failureCause: String?` | The failure as a stable code to compare (hostUnreachable, codeNotFound, serverFull, hostLeft...), the cause of net.failed and net.disconnected; null when failure is. |
| `findGames` | `fun findGames(tags: Map<String, String>, onResult: (List<ScriptNetGame>) -> Unit): Unit` | Lists public Steam games whose tags include the given ones, to the callback; empty without Steam. |
| `host` | `fun host(options: Map<String, Any?>): Boolean` | Starts hosting; options maxPlayers, visibility (public, friends, code), name, tags. Then net.hosted or net.failed. |
| `input` | `fun input(playerId: Int): ScriptInput?` | A player's actions on the host (any player); elsewhere only the local player's. Null otherwise. |
| `invite` | `fun invite(): Boolean` | Opens Steam's invite-friends dialog for the game in progress; false offline or without Steam. |
| `isHost` | `val isHost: Boolean` | True on the host, and offline (the local game is its own host). |
| `isMine` | `fun isMine(entity: ScriptEntity): Boolean` | True when the local player owns the entity; offline always true. |
| `isOnline` | `val isOnline: Boolean` | True while hosting or connected; false offline and while joining. |
| `join` | `fun join(code: String, options: Map<String, Any?>): Boolean` | Joins by join code (Steam or the online service); option name, the player's name. Then net.connected or net.failed. |
| `joinAddress` | `fun joinAddress(address: String, options: Map<String, Any?>): Boolean` | Joins a host by address: 203.0.113.5 (the project's port) or 203.0.113.5:27016; option name, as join. |
| `joinGame` | `fun joinGame(game: ScriptNetGame, options: Map<String, Any?>): Boolean` | Joins a game from findGames; option name, as join. |
| `joinLobby` | `fun joinLobby(lobbyId: String, options: Map<String, Any?>): Boolean` | Joins a Steam lobby by id, the id of net.inviteAccepted (leave a game first); option name, as join. |
| `leave` | `fun leave(): Unit` | Ends the session (the host's leaving ends it for everyone) and goes back offline. |
| `loadScene` | `fun loadScene(name: String): Boolean` | Host: every player loads the scene; net.sceneReady once all did. Offline: a plain load. |
| `localPlayer` | `val localPlayer: ScriptNetPlayer` | This game's player. |
| `on` | `fun on(name: String, handler: (from: Int, payload: Any?) -> Unit): Unit` | Handles a message by name: the handler gets the sender's player id and the payload. |
| `owner` | `fun owner(entity: ScriptEntity): Int?` | The id of the player who owns the entity; null when it is not replicated. |
| `player` | `fun player(id: Int): ScriptNetPlayer?` | The player with this id, or null. |
| `players` | `val players: List<ScriptNetPlayer>` | The players in join order, the host first; offline only the local player. |
| `send` | `fun send(name: String, payload: Any?, to: Int?): Boolean` | Sends a reliable message: a client to the host; the host to one player id, or everyone for null. |
| `setOwner` | `fun setOwner(entity: ScriptEntity, playerId: Int): Boolean` | Host: gives the entity to another player (a steal). |
| `setPlayerData` | `fun setPlayerData(key: String, value: Any?): Boolean` | Sets a key of the local player's data (team, cosmetics), seen by everyone; null removes it. |
| `setReady` | `fun setReady(ready: Boolean): Unit` | Sets the local player's ready flag, seen by everyone. |
| `shared` | `val shared: MutableMap<String, Any?>` | Match state the host writes and everyone reads; net.shared {key} on change. Assign new lists or maps to change them. |
| `spawn` | `fun spawn(prefab: String, owner: Int, position: Vector3f?, rotation: Vector3f?): ScriptEntity?` | Host: spawns a prefab for everyone, owned by a player (0 the host), at a position and rotation. |
| `status` | `val status: String` | offline, hosting, joining, connected or failed. |
| `time` | `val time: Double` | Match clock in seconds: the host's tick; clients use their estimate of it. |

## `ScriptNetGame`

| Member | Signature | Description |
|--------|-----------|-------------|
| `hostName` | `val hostName: String` | The host's name. |
| `id` | `val id: String` | The Steam lobby id, as text. |
| `maxPlayers` | `val maxPlayers: Int` | Most players the game takes. |
| `players` | `val players: Int` | Players in the game. |
| `tags` | `val tags: Map<String, String>` | The host's tags (mode, map). |

## `ScriptNetPlayer`

| Member | Signature | Description |
|--------|-----------|-------------|
| `data` | `val data: Map<String, Any?>` | What the player set with setPlayerData. |
| `id` | `val id: Int` | The player's id: 0 for the host. |
| `isHost` | `val isHost: Boolean` | True for the host. |
| `isLocal` | `val isLocal: Boolean` | True for this game's player. |
| `name` | `val name: String` | The player's name (Steam persona or the name option). |
| `pingMs` | `val pingMs: Int` | Round trip to the host in milliseconds. |
| `ready` | `val ready: Boolean` | The player's ready flag. |

## `ScriptParticleEmitter`

| Member | Signature | Description |
|--------|-----------|-------------|
| `burst` | `fun burst(count: Int): Boolean` | Spawns count particles at once on the next particle update, without (re)starting emission; false under 1. |
| `clear` | `fun clear(): Unit` | Removes every live particle at once. |
| `emissionRate` | `var emissionRate: Float` | Particles per second while playing; negative, NaN or infinite values are ignored. |
| `endColor` | `var endColor: Vector4f` | RGBA at the end of a life, each 0 to 1, blended from startColor; live particles change too. |
| `endSize` | `var endSize: Float` | Size at the end of a life (m); live particles change too. |
| `endSpeedScale` | `var endSpeedScale: Float` | Launch speed left at the end of a life: 1 keeps it, 0 slows to a stop. |
| `gravity` | `var gravity: Vector3f` | World-space acceleration (m/s2); -y falls, +y rises; live particles change too. |
| `isPlaying` | `val isPlaying: Boolean` | True while the emitter emits; live particles may outlast it. |
| `lifetimeMax` | `var lifetimeMax: Float` | Longest life (s) of new particles. |
| `lifetimeMin` | `var lifetimeMin: Float` | Shortest life (s) of new particles. |
| `lit` | `var lit: Boolean` | Lights the particles with the scene's sun, sky and nearby lights; false keeps their own colors. Live particles change too. |
| `litBrightness` | `var litBrightness: Float` | Multiplies the light of lit particles: 1 is as bright as white ground, 2 stands out on sunlit snow; no effect while lit is false. Negative, NaN or infinite values are ignored. Live particles change too. |
| `particleCount` | `val particleCount: Int` | Particles alive now. |
| `play` | `fun play(): Unit` | Starts emitting from the beginning (its burst, then its rate), clearing live particles. |
| `speedMax` | `var speedMax: Float` | Highest launch speed (m/s) of new particles. |
| `speedMin` | `var speedMin: Float` | Lowest launch speed (m/s) of new particles. |
| `startColor` | `var startColor: Vector4f` | RGBA at spawn, each 0 to 1; live particles change too. |
| `startSize` | `var startSize: Float` | Size at spawn (m); live particles change too. |
| `stop` | `fun stop(): Unit` | Stops emitting; live particles finish their lives. |

## `ScriptPhysics`

| Member | Signature | Description |
|--------|-----------|-------------|
| `gravity` | `val gravity: Vector3f` | World gravity vector. |
| `overlapBox` | `fun overlapBox(center: Vector3f, halfExtents: Vector3f, yawDegrees: Float): List<ScriptEntity>` | Entities touching a box (center, halfExtents, yaw degrees), nearest first. |
| `raycast` | `fun raycast(from: Vector3f, to: Vector3f): Float?` | Distance to the closest hit along from->to, or null. |
| `raycastHit` | `fun raycastHit(from: Vector3f, to: Vector3f): ScriptRaycastHit?` | Closest hit along from->to (entity, point, normal, distance), or null. |

## `ScriptPreload`

| Member | Signature | Description |
|--------|-----------|-------------|
| `cancelled` | `val cancelled: Boolean` | True when the scene changed first: it never gets ready. |
| `failures` | `val failures: List<String>` | What could not be loaded: its path and why. |
| `progress` | `val progress: Float` | How much is loaded, 0 to 1; never falls. |
| `ready` | `val ready: Boolean` | True once everything is loaded, except failures. |

## `ScriptQuestReward`

| Member | Signature | Description |
|--------|-----------|-------------|
| `amount` | `val amount: Int` | How much of it the quest gives. |
| `id` | `val id: String` | Which one it is, such as a currency or an item; may be blank. |
| `kind` | `val kind: String` | What the reward is: xp, skillPoints, or a kind of the game. |

## `ScriptQuests`

| Member | Signature | Description |
|--------|-----------|-------------|
| `complete` | `fun complete(quest: String, objective: String): Unit` | Completes an objective of the quest at once. |
| `fail` | `fun fail(id: String): Unit` | Fails the quest. |
| `onCompleted` | `fun onCompleted(handler: (id: String) -> Unit): Unit` | Calls the handler with the id of each quest completed, before a script update; removed with the script. |
| `progress` | `fun progress(quest: String, objective: String): Int` | The progress of an objective of the quest, from 0 to its goal. |
| `report` | `fun report(quest: String, objective: String, amount: Int): Unit` | Adds to the progress of an objective of the quest; reaching its goal completes the objective. |
| `rewards` | `fun rewards(id: String): List<ScriptQuestReward>` | The rewards declared for the quest, whatever its state; empty for an unknown one. The engine pays xp and skillPoints; a script pays the other kinds. |
| `start` | `fun start(id: String): Unit` | Starts the quest when it is available. |
| `state` | `fun state(id: String): String` | The state of the quest: locked, available, active, completed or failed. |

## `ScriptRagdoll`

| Member | Signature | Description |
|--------|-----------|-------------|
| `bonesBuilt` | `val bonesBuilt: Boolean` | True once the physics system built the bones (first physics step of Play). |
| `goLimp` | `fun goLimp(): Boolean` | Goes limp (RAGDOLL): the bones fall with their current motion; false when already limp. |
| `limp` | `val limp: Boolean` | True in RAGDOLL and POWERED. |
| `power` | `fun power(): Boolean` | Goes limp with motors (POWERED) reaching for the animation pose; false when already powered. |
| `recover` | `fun recover(): Boolean` | Back to ANIMATED at the entity's own position (teleport its body first); false when already animated. |
| `state` | `val state: String` | ANIMATED (animation drives the bones), RAGDOLL (limp) or POWERED (limp, motors pull toward the animation pose). |

## `ScriptRandom`

| Member | Signature | Description |
|--------|-----------|-------------|
| `chance` | `fun chance(p: Float): Boolean` | True with probability p (0 never, 1 always). |
| `nextFloat` | `fun nextFloat(): Float` | Random float in [0, 1). |
| `nextInt` | `fun nextInt(until: Int): Int` | Random integer in [0, until), or in [from, until) with two arguments. |
| `nextInt` | `fun nextInt(from: Int, until: Int): Int` | Random integer in [0, until), or in [from, until) with two arguments. |
| `range` | `fun range(min: Float, max: Float): Float` | Random float in [min, max). |
| `reseed` | `fun reseed(seed: Long): Unit` | Switches the game to a new seed and rewinds every stream. |
| `seed` | `val seed: Long` | The game's random seed (project setting unless overridden). |
| `stream` | `fun stream(name: String): ScriptRandomStream` | The named stream shared by every script using that name. |

## `ScriptRandomStream`

| Member | Signature | Description |
|--------|-----------|-------------|
| `chance` | `fun chance(p: Float): Boolean` | True with probability p (0 never, 1 always). |
| `nextFloat` | `fun nextFloat(): Float` | Random float in [0, 1). |
| `nextInt` | `fun nextInt(until: Int): Int` | Random integer in [0, until), or in [from, until) with two arguments. |
| `nextInt` | `fun nextInt(from: Int, until: Int): Int` | Random integer in [0, until), or in [from, until) with two arguments. |
| `range` | `fun range(min: Float, max: Float): Float` | Random float in [min, max). |

## `ScriptRaycastHit`

| Member | Signature | Description |
|--------|-----------|-------------|
| `distance` | `val distance: Float` | Distance from the ray start to the hit. |
| `entity` | `val entity: ScriptEntity?` | The entity that was hit; null for colliders without one (terrain). |
| `normal` | `val normal: Vector3f` | World-space surface normal at the hit. |
| `point` | `val point: Vector3f` | World-space hit position. |

## `ScriptRenderer`

| Member | Signature | Description |
|--------|-----------|-------------|
| `loading` | `val loading: Boolean` | True until what was asked for is shown or has failed. |
| `material` | `val material: String?` | Asset path of the .skmat shown now; null when the material comes from no file. |
| `model` | `val model: String?` | Asset path of the model shown now; null without one. |
| `setMaterial` | `fun setMaterial(path: String?): Unit` | Shows a .skmat on every part, read as for setModel; null shows the model's own materials. Changes together with a model asked for meanwhile. |
| `setModel` | `fun setModel(path: String): Unit` | Shows another model (asset path, GUID or engine: reference): in this frame when it is loaded already, else read in the background; the old look stays until it is ready, and for good when the file cannot be used (logged). |

## `ScriptReplay`

| Member | Signature | Description |
|--------|-----------|-------------|
| `canExport` | `val canExport: Boolean` | True when this platform makes videos; false in headless runs. |
| `cancel` | `fun cancel(): Boolean` | Cancels the export: onDone gets the code cancelled and no file is left; false when none runs. |
| `export` | `fun export(preset: String, start: Float, end: Float, hud: Boolean, onProgress: (progress: Float, stage: String) -> Unit, onDone: (ScriptReplayVideo) -> Unit): Unit` | Exports from start to end seconds of the recording to a video, the game standing still meanwhile. onProgress gets 0 to 1 and the stage (preparing, sound, picture, saving), onDone the result, once. In Lua and TypeScript: export({preset, start, end, hud, onProgress}, onDone). |
| `isAvailable` | `val isAvailable: Boolean` | True when the scene records a replay and has played a moment. |
| `isExporting` | `val isExporting: Boolean` | True while an export started by a script runs. |
| `isOpen` | `val isOpen: Boolean` | True while the Replay screen is open. |
| `open` | `fun open(): Boolean` | Opens the Replay screen after this frame; false when there is nothing to replay or a video is exported. |
| `presets` | `val presets: List<String>` | The export presets: share (1080p, 30 fps), smooth (1080p, 60 fps), small (720p). |
| `seconds` | `val seconds: Float` | Seconds recorded, up to what the Replay component keeps. |

## `ScriptReplayVideo`

| Member | Signature | Description |
|--------|-----------|-------------|
| `code` | `val code: String` | saved, no_replay, unsupported, busy, invalid_preset, invalid_clip, not_enough_space, disk_full, cancelled or failed. |
| `freeMegabytes` | `val freeMegabytes: Int` | Space left, for not_enough_space. |
| `name` | `val name: String` | The file's name, to show the player. |
| `neededMegabytes` | `val neededMegabytes: Int` | Space the video needs, for not_enough_space. |
| `ok` | `val ok: Boolean` | True when the video is saved. |
| `uri` | `val uri: String` | Where the video is. |

## `ScriptRigidBody`

| Member | Signature | Description |
|--------|-----------|-------------|
| `angularVelocity` | `var angularVelocity: Vector3f` | Angular velocity in rad/s. |
| `gravityScale` | `var gravityScale: Float` | Multiplies the world gravity on this body (0 floats, negative rises); live, in Play too. |
| `linearVelocity` | `var linearVelocity: Vector3f` | Linear velocity in m/s. |
| `mass` | `var mass: Float` | Mass in kilograms. |
| `teleport` | `fun teleport(position: Vector3f, rotation: Vector3f?): Boolean` | Moves the body to a position (and Euler rotation in degrees), stopped; false for NaN or infinite input. |
| `useCCD` | `var useCCD: Boolean` | Continuous collision: a fast, small body sweeps its path instead of passing through thin walls; always false on a character body. |

## `ScriptSaves`

| Member | Signature | Description |
|--------|-----------|-------------|
| `data` | `val data: MutableMap<String, Any?>` | The game's own values (numbers, text, booleans, Vector3f, lists, maps), kept in every save and put back by load; event saves.loaded follows a load. Shared by all scripts, emptied when Play starts. |
| `delete` | `fun delete(slot: String): Boolean` | Deletes the slot; false when it held nothing. |
| `exists` | `fun exists(slot: String): Boolean` | True when the slot holds a save. |
| `load` | `fun load(slot: String): Boolean` | Loads the slot into the running scene; false when empty, from another engine version, or unreadable. |
| `save` | `fun save(slot: String): Boolean` | Saves the running scene in the slot (letters, digits, '-', '_'); false on failure. |
| `slots` | `fun slots(): List<String>` | Names of the slots that hold a save, sorted. |

## `ScriptScatterItem`

| Member | Signature | Description |
|--------|-----------|-------------|
| `detach` | `fun detach(): Boolean` | Takes the item out of the terrain before moving or keeping it; recorded as taken. |
| `isRecording` | `val isRecording: Boolean` | True while the terrain remembers what happens to the item (Play, exported game). |
| `ruleId` | `val ruleId: String` | Id of the scatter rule that placed the item. |

## `ScriptScene`

| Member | Signature | Description |
|--------|-----------|-------------|
| `clouds` | `val clouds: ScriptClouds?` | The scene's clouds, to change the weather; null when its root has no Cloud Layer. |
| `destroy` | `fun destroy(entity: ScriptEntity): Boolean` | Removes the entity and its children at the end of this frame's script update; false when not in the scene. |
| `find` | `fun find(name: String): ScriptEntity?` | First entity with the given name, or null. |
| `findAll` | `fun findAll(name: String): List<ScriptEntity>` | All entities with the given name. |
| `load` | `fun load(sceneName: String): Boolean` | Enters the scene with that name as saved once this frame is done, even the running one; false when there is none. Values that must survive go in ctx.saves.data. |
| `name` | `val name: String` | Name of the running scene. |
| `preload` | `fun preload(prefabs: List<String>, onReady: (ScriptPreload) -> Unit): ScriptPreload` | Loads prefabs in the background so that spawning them later does not stop the game; the callback runs once they are loaded. Returns the progress. |
| `restart` | `fun restart(): Boolean` | Restarts the scene as the pause menu's Restart does, once this frame is done; false when unavailable. |
| `spawn` | `fun spawn(prefab: String, position: Vector3f?, parent: ScriptEntity?): ScriptEntity?` | Creates a prefab (project asset path, or engine id such as "crate") at a world position, under an optional parent; null (warned) when it cannot. |
| `spawnPrimitive` | `fun spawnPrimitive(shape: String, position: Vector3f?, parent: ScriptEntity?, body: String): ScriptEntity?` | Creates a cube, sphere, cylinder or plane with a collider and a static, dynamic or no body; null (warned) for an unknown shape. |

## `ScriptShop`

| Member | Signature | Description |
|--------|-----------|-------------|
| `buy` | `fun buy(shop: String, item: String, quantity: Int): Boolean` | Buys items from a shop into this entity's inventory; false, with no change, when it cannot. |
| `onPurchased` | `fun onPurchased(handler: (shop: String, item: String, quantity: Int) -> Unit): Unit` | Calls the handler with the shop, item and quantity of each purchase, before a script update; removed with the script. |
| `sell` | `fun sell(shop: String, item: String, quantity: Int): Boolean` | Sells items from this entity's inventory back to a shop. |
| `stock` | `fun stock(shop: String, item: String): Int` | What is left of an item in a shop: -1 when unlimited. |

## `ScriptSkills`

| Member | Signature | Description |
|--------|-----------|-------------|
| `activate` | `fun activate(skill: String): Boolean` | Uses an active skill: its cost, cooldown and timed bonuses; false, with no change, when it is refused. |
| `addPoints` | `fun addPoints(amount: Int): Unit` | Gives points to spend. |
| `addXp` | `fun addXp(amount: Long): Unit` | Gives XP; it can pass several levels at once. |
| `canActivate` | `fun canActivate(skill: String): String` | Empty when the skill can be used now, else why not: no_skills, unknown, passive, locked, cooldown or cost. |
| `canUnlock` | `fun canUnlock(skill: String): String` | Empty when the next rank can be bought, else why not: no_skills, unknown, max_rank, excluded, locked_by_skill, level, quest or points. |
| `cooldown` | `fun cooldown(skill: String): Float` | Seconds until a skill can be used again. |
| `grant` | `fun grant(skill: String): Unit` | Gives one rank for free, whatever the skill requires; a refund never takes it back. |
| `level` | `val level: Int` | The character's level, from 1. |
| `of` | `fun of(entity: ScriptEntity): ScriptSkills` | The skills of another entity. |
| `onActivated` | `fun onActivated(handler: (skill: String, rank: Int) -> Unit): Unit` | Calls the handler with each skill this entity uses and its rank, before a script update; removed with the script. |
| `onLevelUp` | `fun onLevelUp(handler: (level: Int, points: Int) -> Unit): Unit` | Calls the handler with each level reached and the points it gave, before a script update; removed with the script. |
| `onUnlocked` | `fun onUnlocked(handler: (skill: String, rank: Int) -> Unit): Unit` | Calls the handler with each skill that gains a rank and its new rank, before a script update; removed with the script. |
| `points` | `val points: Int` | Points left to spend. |
| `rank` | `fun rank(skill: String): Int` | The rank of a skill; 0 while it is locked. |
| `refund` | `fun refund(skill: String): Boolean` | Takes back the last bought rank for its points; false when it cannot be, or another skill needs it. |
| `respec` | `fun respec(tree: String): Boolean` | Takes back every bought rank of a tree, or of every tree when empty; false when nothing changed. |
| `setSlot` | `fun setSlot(slot: String, skill: String): Unit` | Puts a skill on an input action (skill.slot1); an empty skill gives the slot back to the component's. |
| `unlock` | `fun unlock(skill: String): Boolean` | Buys the next rank of a skill; false, with no change, when it is refused. |
| `xp` | `val xp: Long` | XP gained since the current level was reached. |
| `xpToNext` | `val xpToNext: Long` | XP still missing to the next level; 0 at the last one. |

## `ScriptStatModifier`

| Member | Signature | Description |
|--------|-----------|-------------|
| `amount` | `val amount: Float` | The amount added, added as a fraction, or multiplied by. |
| `duration` | `val duration: Float` | Seconds until it expires; 0 or less lasts until removed. |
| `maxStacks` | `val maxStacks: Int` | How many applications of the stackKey stack; more refresh the duration. |
| `op` | `val op: String` | The operation: add, percentAdd or multiply. |
| `stackKey` | `val stackKey: String` | Applications sharing this key stack (and are removed by it); empty: no stacking. |
| `stat` | `val stat: String` | The stat the modifier applies to. |

## `ScriptStats`

| Member | Signature | Description |
|--------|-----------|-------------|
| `addModifier` | `fun addModifier(stat: String, op: String, amount: Float, source: String, duration: Float): Unit` | Applies a modifier (op: add, percentAdd or multiply) to a stat; a duration above 0 expires it. The source names who applied it. Pass a ScriptStatModifier (a table or object with its fields in Lua and TypeScript) for a buff that stacks. |
| `addModifier` | `fun addModifier(modifier: ScriptStatModifier): Unit` | Applies a modifier (op: add, percentAdd or multiply) to a stat; a duration above 0 expires it. The source names who applied it. Pass a ScriptStatModifier (a table or object with its fields in Lua and TypeScript) for a buff that stacks. |
| `base` | `fun base(stat: String): Float` | The base value of a stat, before modifiers. |
| `get` | `fun get(stat: String): Float` | The final value of a stat: base, modifiers and limits applied; 0 for an unknown stat. |
| `of` | `fun of(entity: ScriptEntity): ScriptStats` | The stats of another entity. |
| `onChanged` | `fun onChanged(handler: (stat: String, old: Float, new: Float) -> Unit): Unit` | Calls the handler with the stat and its old and new values whenever one changes, before a script update; removed with the script. |
| `removeBySource` | `fun removeBySource(source: String): Int` | Removes every modifier applied with the source; returns how many. |
| `setBase` | `fun setBase(stat: String, value: Float): Unit` | Sets the base value of a declared stat. |

## `ScriptSystemContext`

| Member | Signature | Description |
|--------|-----------|-------------|
| `entities` | `val entities: List<ScriptEntity>` | Entities with every required component, in scene order. |
| `events` | `val events: ScriptEvents` | Events shared by the project scripts, and engine events. |
| `input` | `val input: ScriptInput` | Keyboard, mouse and named-action input. |
| `log` | `val log: ScriptLog` | Writes to the editor console under the script's path. |
| `scene` | `val scene: ScriptScene` | Find entities in the running scene. |
| `time` | `val time: ScriptTime` | Frame timing of this system. |

## `ScriptTime`

| Member | Signature | Description |
|--------|-----------|-------------|
| `deltaTime` | `val deltaTime: Float` | Seconds since the previous frame; the fixed step in onFixedUpdate. |
| `elapsed` | `val elapsed: Float` | Seconds since the script started. |
| `fixedDeltaTime` | `val fixedDeltaTime: Float` | Seconds per physics step: 1 / the project's physics rate. |

## `ScriptTransform`

| Member | Signature | Description |
|--------|-----------|-------------|
| `orientation` | `val orientation: Quaternionfc` | The rotation as a quaternion (x, y, z, w): a copy, read it again after a change. |
| `position` | `val position: Vector3f` | Position relative to the parent (the world without one), mutable and backed by the entity's transform. |
| `rotation` | `val rotation: Vector3f` | Euler XYZ angles in degrees, live: rotation.y += 90 * dt turns the entity. |
| `scale` | `val scale: Vector3f` | Scale per axis. |
| `setOrientation` | `fun setOrientation(orientation: Quaternionfc): Unit` | Sets the rotation from a quaternion (normalized); rotation then shows its Euler angles. |
| `worldOrientation` | `val worldOrientation: Quaternionfc` | The rotation in the world as a quaternion (x, y, z, w), a copy. |
| `worldPosition` | `val worldPosition: Vector3f` | Where the entity is in the world, through all its parents (a copy); on a bone, where the bone was in the last frame, moved along with the character since. |

## `ScriptUiButton`

| Member | Signature | Description |
|--------|-----------|-------------|
| `labelArgs` | `var labelArgs: List<String>` | Values filling the label's placeholders; an @some.key arg is that key's text. |
| `labelKey` | `var labelKey: String` | String-table key of the button's label, translated in the current language. |

## `ScriptUiClick`

| Member | Signature | Description |
|--------|-----------|-------------|
| `entity` | `val entity: ScriptEntity` | The clicked button's entity (event ui.clicked). |

## `ScriptUiElement`

| Member | Signature | Description |
|--------|-----------|-------------|
| `focus` | `fun focus(): Unit` | Gives this button, slider or list the focus at the next UI update that shows it. |
| `focused` | `val focused: Boolean` | True while this button, slider or list has the keyboard/gamepad focus. |
| `interactable` | `var interactable: Boolean` | When false, the element and its children ignore clicks and focus. |
| `visible` | `var visible: Boolean` | Whether the element and its children are shown; on a canvas, the whole canvas. |

## `ScriptUiFocusChange`

| Member | Signature | Description |
|--------|-----------|-------------|
| `from` | `val from: ScriptEntity?` | Widget the focus or the pointer left, or null. |
| `to` | `val to: ScriptEntity?` | Widget that has the focus or the pointer now, or null. |

## `ScriptUiProgressBar`

| Member | Signature | Description |
|--------|-----------|-------------|
| `value` | `var value: Float` | How much of the bar is filled, 0 to 1; a write is clamped, NaN ignored. |

## `ScriptUiSlider`

| Member | Signature | Description |
|--------|-----------|-------------|
| `enabled` | `var enabled: Boolean` | When false, the slider is dimmed and ignores mouse, keyboard and gamepad. |
| `max` | `val max: Float` | Value at the right end of the track; see setRange. |
| `min` | `val min: Float` | Value at the left end of the track; see setRange. |
| `setRange` | `fun setRange(min: Float, max: Float): Boolean` | Sets both ends of the track and clamps value; false for bad ends. |
| `step` | `var step: Float` | Distance between two values, and what one key press adds; 0 slides freely. |
| `value` | `var value: Float` | Where the slider stands; a write is clamped, rounded to step and sends no event. |

## `ScriptUiSliderChange`

| Member | Signature | Description |
|--------|-----------|-------------|
| `entity` | `val entity: ScriptEntity` | The entity of the slider the player moved (event ui.value_changed). |
| `value` | `val value: Float` | The slider's new value. |

## `ScriptUiText`

| Member | Signature | Description |
|--------|-----------|-------------|
| `args` | `var args: List<String>` | Values filling the key's format placeholders, in order. |
| `color` | `var color: Vector4f` | Text color, RGBA in [0, 1]; its alpha fades the outline and shadow; reads a copy, assign to change it. |
| `key` | `var key: String` | String-table key of the text shown, translated in the current language. |
| `outlineColor` | `var outlineColor: Vector4f` | Color of the edge around the letters, RGBA; reads a copy, assign to change it. |
| `outlineWidth` | `var outlineWidth: Float` | Width of the edge in canvas units, up to about a tenth of the font size; 0 = none. |
| `shadowColor` | `var shadowColor: Vector4f` | Color of the drop shadow, RGBA; reads a copy, assign to change it. |
| `shadowX` | `var shadowX: Float` | Shadow offset to the right in canvas units; no shadow while shadowX and shadowY are 0. |
| `shadowY` | `var shadowY: Float` | Shadow offset down in canvas units. |
| `visible` | `var visible: Boolean` | Whether the UI element is shown. |

## `ScriptUiTextInput`

| Member | Signature | Description |
|--------|-----------|-------------|
| `keyboardOpen` | `val keyboardOpen: Boolean` | True while the text input's on-screen keyboard is open. |
| `maxLength` | `val maxLength: Int` | Most characters the text input takes. |
| `text` | `var text: String` | What the player typed; setting it is clipped to maxLength characters. |

## `ScriptUiTextSubmit`

| Member | Signature | Description |
|--------|-----------|-------------|
| `entity` | `val entity: ScriptEntity` | The submitted text input's entity (event ui.text_submitted). |
| `text` | `val text: String` | The text the input held when submitted. |

## `ScriptVehicle`

| Member | Signature | Description |
|--------|-----------|-------------|
| `brake` | `var brake: Float` | 0 (off) to 1 (full brake). |
| `forward` | `val forward: Vector3f` | Chassis forward direction in world space. |
| `gear` | `val gear: Int` | Gear after the last physics step: 1 is first, 0 neutral, -1 the first reverse gear. |
| `groundedWheels` | `val groundedWheels: Int` | Wheels touching the ground at the last physics step. |
| `handBrake` | `var handBrake: Float` | 0 (off) to 1 (full hand brake), usually on the rear wheels. |
| `rpm` | `val rpm: Float` | Engine RPM after the last physics step, never negative; 0 before the first. |
| `speed` | `val speed: Float` | Speed along forward in m/s; negative while reversing. |
| `steering` | `var steering: Float` | -1 (left) to 1 (right). |
| `throttle` | `var throttle: Float` | -1 (reverse) to 1 (forward); set every frame. |
| `wheels` | `val wheels: List<ScriptWheel>` | Each wheel's state after the last physics step, in wheel order. |

## `ScriptVehicleDriver`

| Member | Signature | Description |
|--------|-----------|-------------|
| `distance` | `val distance: Float` | Metres along the path from its first point, after the last physics step. |
| `driving` | `var driving: Boolean` | False: brakes and stands still, for a start grid or after the finish. |
| `lap` | `var lap: Int` | Times it has crossed the path's first point; set it to 0 to start the race again, after moving the vehicle back to the grid. |
| `path` | `var path: ScriptEntity?` | The entity with the DrivingPath, found by its name; null: the path nearest to the vehicle. Reads the one it follows. |
| `putBack` | `fun putBack(): Boolean` | Puts the vehicle back on the path where it last drove on it, at rest, once no other vehicle is within 6 m; false without a path or when disabled. |
| `skill` | `var skill: Float` | 0 to 1: how much of the tyres' grip it uses, and how much throttle. |

## `ScriptWeaponAmmo`

| Member | Signature | Description |
|--------|-----------|-------------|
| `magazine` | `val magazine: Int` | The rounds loaded in the weapon. |
| `reserve` | `val reserve: Int` | The ammo item's count in the inventory; -1 for a weapon with no ammo item. |

## `ScriptWeapons`

| Member | Signature | Description |
|--------|-----------|-------------|
| `active` | `val active: String` | The id of the weapon in hand; empty when none. |
| `ammo` | `fun ammo(weapon: String): ScriptWeaponAmmo` | The ammo of a weapon, or of the one in hand when empty. |
| `detonate` | `fun detonate(): Unit` | Sets off, on the next update, every remote charge (C4) this entity has out, whatever weapon is in hand. |
| `fire` | `fun fire(hold: Boolean): Unit` | Shoots on the next update as a trigger press; hold keeps it held for an automatic weapon. |
| `give` | `fun give(weapon: String, ammo: Int): Boolean` | Adds a weapon and rounds of its ammo item to the inventory; false when nothing was given. |
| `has` | `fun has(weapon: String): Boolean` | Whether the weapon is carried. |
| `onFired` | `fun onFired(handler: (weapon: String) -> Unit): Unit` | Calls the handler with the weapon id of each shot this entity fires, before a script update; removed with the script. |
| `onHit` | `fun onHit(handler: (weapon: String, target: ScriptEntity, damage: Float) -> Unit): Unit` | Calls the handler with the weapon, target and damage of each hit this entity lands, before a script update; removed with the script. |
| `owned` | `val owned: List<String>` | The ids of the carried weapons, in slot order. |
| `releaseFire` | `fun releaseFire(): Unit` | Lets go of the trigger held by fire(hold). |
| `reload` | `fun reload(): Unit` | Reloads the weapon in hand on the next update. |
| `switchTo` | `fun switchTo(weapon: String): Boolean` | Takes a weapon in hand; false, with no change, when it is not carried. |

## `ScriptWheel`

| Member | Signature | Description |
|--------|-----------|-------------|
| `angularVelocity` | `val angularVelocity: Float` | Spin speed in rad/s, positive when rolling forward. |
| `compression` | `val compression: Float` | Suspension compression from full extension, in metres. |
| `contactPoint` | `val contactPoint: Vector3f?` | World point where the wheel touches the ground (a copy); null when airborne. |
| `contactSurface` | `val contactSurface: String?` | Surface id under the wheel (asphalt, grass...); null if airborne or unknown. |
| `grounded` | `val grounded: Boolean` | True when the wheel touches the ground. |
| `lateralSlip` | `val lateralSlip: Float` | Slip angle in radians: high while drifting. |
| `load` | `val load: Float` | Force pressing the wheel on the ground, in newtons. |
| `longitudinalSlip` | `val longitudinalSlip: Float` | Slip ratio along the wheel: high while spinning up or locked. |
| `rotationAngle` | `val rotationAngle: Float` | Spin angle in radians, 0 to 2π. |
| `steerAngle` | `val steerAngle: Float` | Steering angle in radians; positive steers right. |

## `ScriptWorldText`

| Member | Signature | Description |
|--------|-----------|-------------|
| `args` | `var args: List<String>` | Values filling the key's placeholders; an @some.key arg is that key's text. |
| `color` | `var color: Vector4f` | Text color, RGBA in [0, 1] (alpha 0 hides it); reads a copy, assign to change it. |
| `key` | `var key: String` | String-table key of the text, translated in the current language; empty shows text. |
| `text` | `var text: String` | Text shown as is, only while key is empty; \n starts a new line. |

## `Vector3f`

| Member | Signature | Description |
|--------|-----------|-------------|
| `x` | `var x: Float` | X component. |
| `y` | `var y: Float` | Y component. |
| `z` | `var z: Float` | Z component. |
| `length` | `fun length(): Float` | Euclidean length. |
| `normalize` | `fun normalize(): Vector3f` | Scales to unit length (in place). |
| `add` | `fun add(v: Vector3f): Vector3f` | Adds a vector (in place). |
| `sub` | `fun sub(v: Vector3f): Vector3f` | Subtracts a vector (in place). |
| `mul` | `fun mul(scalar: Float): Vector3f` | Multiplies by a scalar (in place). |
| `dot` | `fun dot(v: Vector3f): Float` | Dot product. |
