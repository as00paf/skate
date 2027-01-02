---
name: skate-scripting
description: "Game logic in scripts: the script lifecycle, `ctx`, events between scripts, saves, seeded random numbers and hot reload; Kotlin `.kts` first. Use for writing or fixing scripts and their inspector properties. Not for placing entities (skate-scenes) or testing a run (skate-testing)."
---

# Skate Scripting

Game logic is scripts under `Assets/Scripts/`: Kotlin Script (`.kts`) first; Lua (`.lua`) and, on desktop,
TypeScript (`.ts`) use the same API. A script runs on the entity it is attached to through a Script component
(`ScriptComponent`). The engine calls its lifecycle functions, each with `ctx`, the script's whole view of the game.
The full API (every type, member and signature) is in `references/script-api.md`; never call a member that is not
listed there.

## Lifecycle

```kotlin
onCreate { ctx -> }                 // once, when the scene starts (or the entity is created)
onUpdate { ctx, dt -> }             // every frame; dt in seconds
onFixedUpdate { ctx, dt -> }        // before every physics step (dt = 1 / physics rate); move bodies here
onDestroy { ctx -> }                // when the entity or the scene goes away
```

Top-level `val` and `var` are the script's own state; each attached entity gets its own instance. The editor
hot-reloads a script when you save it: top-level values start again, `ctx.state` survives the reload, and
ctx.reloadCount says how many times it happened. In the `.kts` file, the script API types, `Vector3f` and
`Vector4f` are imported for you; import anything else (`kotlin.math.sin`) yourself.

## What `ctx` gives you

| Need | Use |
|---|---|
| This entity, its transform | `ctx.entity`, `ctx.entity.transform.position` (mutable, world space) |
| Other entities | `ctx.scene.find("Name")`, `ctx.scene.findAll("Coin")`, `ctx.scene.destroy(e)` |
| A component of an entity | `e.getComponent(ScriptRigidBody::class)` (also `ScriptVehicle`, `ScriptAudioSource`, `ScriptUiText`, `ScriptWorldText`, `ScriptMaterial`, `ScriptHealth`, `ScriptAi`, `ScriptNavAgent`); null when it has none. Lua and TypeScript ask by name, without `Script`: `e.getComponent("Material")` |
| Another model or material | `ScriptRenderer` (Lua, TypeScript: `"Renderer"`): `setModel("Assets/Models/SledGold.glb")`, `setMaterial("Assets/Materials/Gold.skmat")` (null: the model's own materials). One entity shows every look; no hidden part per look. Files load in the background (`loading`); a model already loaded (shown before, or `ctx.scene.preload`) shows in the same frame, on every part that asks. A bad path logs an error and keeps the old look. Write full paths in quotes, or the export does not pack the file |
| The chase camera | `ScriptFollowCamera` on the camera object: `yawOffset = 180f` looks back (0 puts it back), `speedFov` and `speedFovAt` widen the view with the speed of the target's body (a target moved by position widens nothing), `currentFov` reads the widened view, `fov` sets the view and keeps the player's own choice in proportion, `lookAhead` turns into corners, `maxTrail` limits how far it falls behind, `shake(0.5f)` |
| Race against the computer | `ScriptVehicleDriver` on a car (Lua, TypeScript: `"VehicleDriver"`): `skill`, `driving` (false waits on the grid), `lap` (1 from the start line on), `distance`, `path`, `putBack()`. `ScriptDrivingPath` on the path (`"DrivingPath"`): `length`, `distanceAt(position)`, `pointAt(distance, offset)`, `directionAt(distance)`. Grid: `pointAt(-8f, 3f)`, 8 m before the line and 3 m to the right. Who leads: compare `lap * length + distance`; use `distanceAt` for the player's car. To race again, teleport the car to the grid and set `lap = 0` |
| A particle effect | `ScriptParticleEmitter`: `burst(30)`, `play()`, `stop()`. One emitter serves every variant: set `startColor`, `endColor`, `startSize`, `endSize`, `speedMin`, `speedMax`, `endSpeedScale`, `lifetimeMin`, `lifetimeMax`, `gravity`, `lit` (true: lit by the scene), `litBrightness` (2: lit powder stands out on sunlit snow) or `emissionRate` first. Colors, sizes, `lit` and `litBrightness` also change the live particles, speeds and lifetimes only new ones |
| The weather | `ctx.scene.clouds?.transitionTo("CLOUDY", 20f)` eases the clouds to a preset (`CLEAR_DAY`, `CLOUDY`, `FOGGY`, `SUNSET`) in 20 seconds, `applyPreset` at once; null when the scene root has no Cloud Layer |
| Player input | `ctx.input.action("game.move_x")` (-1 to 1), `ctx.input.isActionDown`, `ctx.input.wasActionPressed`; local multiplayer (one gamepad each, keyboard single-player only): `ctx.input.player(1).action(...)`, `.isConnected`, `ctx.input.playerCount` |
| A prop that breaks | `ctx.events.on("physics.fractured") { e -> val b = e as ScriptBreak }`, once per prop with a Destructible: `b.target`, `b.attacker` (null when nobody is known), `b.point`, `b.impulse`, `b.surface`. `ScriptDestructible.broken` (Lua, TypeScript: `"Destructible"`) reads one prop at any time. Do not test `visible` for it |
| Where a hand, a head or a child entity is | `ctx.entity.getComponent<ScriptAnimator>()?.bonePosition("RIGHT_HAND")` (a humanoid name, or the bone's name in the model; null without it) and `boneOrientation`; `entity.transform.worldPosition` and `worldOrientation` for any entity, also one on a bone. Copies, in the world; `transform.position` is relative to the parent |
| What a character is doing | `ScriptCharacter` (Lua, TypeScript: `"Character"`): `traversal` (`NONE`, `VAULT`, `HANG`...), `posture` (`STAND`, `CROUCH`, `CRAWL`, `SLIDE`, `BALANCE`), `swim` (`NONE`, `TREAD`...), `grounded`. Each change is told once: `ctx.events.on("character.traversal") { e -> val c = e as Map<*, *> }` with `c["character"]`, `c["from"]`, `c["to"]`; also `character.posture`, `character.swim`, and `character.grounded` (with `grounded`) |
| Why a move did not start | `ctx.events.on("character.move_refused")` with `character`, `move` (`GRAB`, `VAULT`...) and `reason`: `TOO_HIGH`, `TOO_FAR`, `TOO_CLOSE`, `ANGLE`, `TOO_DEEP`, `TOO_NARROW`, `TOO_SLOW`, `NO_LANDING`, `NO_HEADROOM`, `BLOCKED`, `OUT_OF_REACH` |
| Physics queries | `ctx.physics.raycastHit(from, to)`, `ctx.physics.overlapBox(center, halfExtents)` (see `skate-physics`) |
| Talk to other scripts | `ctx.events.emit("score.changed", 10)`, `ctx.events.on("score.changed") { payload -> }` |
| Time | `ctx.time.elapsed`, `ctx.time.deltaTime` |
| Random numbers | `ctx.random.range(0f, 1f)`, `ctx.random.chance(0.25f)`; the same project seed gives the same game |
| Skills, stats, quests | `ctx.skills.unlock("dash")`, `ctx.stats.get("mana")`, `ctx.quests.start("orbs")` (below) |
| Achievements | `ctx.achievements.report("stars")`, `ctx.achievements.progress("stars")`, `ctx.achievements.goal("stars")` (below) |
| Saves | `ctx.saves.save("slot1")`, `ctx.saves.load("slot1")`, `ctx.saves.exists("slot1")` |
| Change scene | `ctx.scene.load("Level2")` (the scene must be in the project); it is always entered as saved, even the running one, so values that must survive go in `ctx.saves.data`; `ctx.scene.name` is the running one |
| Load prefabs ahead (loading screen, behind a menu) | `ctx.scene.preload(listOf("Assets/Prefabs/RiderA.prefab")) { ctx.scene.load("Level1") }` in `onCreate`: spawning them later does not stop the game. It returns `progress` (0 to 1), `ready` and `failures`. Sounds, UI images and scripts of a prefab are not loaded ahead; a scene change cancels what is still loading, so change scene in the callback. Loaded prefabs stay loaded in the next scene |
| Online play, leaderboards | `ctx.net` (host, join, shared state, messages), `ctx.leaderboards` (submit, top): see `skate-online` |
| Replays, highlight videos | `ctx.replay` (open, export, cancel; below) |
| Inspector values | `ctx.properties["speed"]` (a string; declare it, below) |
| Logging | `ctx.log.info`, `ctx.log.warn`, `ctx.log.error` |

## Inspector properties

Declare a tunable value with one comment line; the editor shows it in the inspector and stores it on the Script
component, so a designer tunes it without touching code:

```kotlin
// @param speed: Float = 5.0
// @param coinTag: String = Coin
```

Types: `String`, `Float`, `Int`, `Bool`. Read with `ctx.properties["speed"]?.toFloatOrNull() ?: 5f`. Set from the
command line with `script.editProperties` (values are strings, the whole set).
`ctx.properties` already holds the `@param` default when the scene stores no value: change that default, not the `?: 5f`.

## Worked example: collect coins, keep score

`Assets/Scripts/CoinCollector.kts`, attached to the player:

```kotlin
// Collects every entity named "Coin" the player touches and keeps the score.
// @param pickupRadius: Float = 1.0

var score = 0

onCreate { ctx ->
    score = (ctx.state["score"] as? Int) ?: 0
    ctx.log.info("${ctx.entity.name} collects coins")
}

onUpdate { ctx, dt ->
    val radius = ctx.properties["pickupRadius"]?.toFloatOrNull() ?: 1f
    val me = ctx.entity.transform.position
    for (coin in ctx.scene.findAll("Coin")) {
        coin.transform.rotation.y += 90f * dt
        if (coin.transform.position.distance(me) < radius) {
            ctx.scene.destroy(coin)
            score += 1
            ctx.state["score"] = score
            ctx.events.emit("score.changed", score)
            ctx.scene.find("CoinSound")?.getComponent(ScriptAudioSource::class)?.play()
        }
    }
    if (ctx.input.wasActionPressed("game.save")) ctx.saves.save("quick")
}
```

Attach it and set its property (the entity must exist; `skate-scenes`):

```
skate op component.add . --scene MainScene --entity Player --type ScriptComponent
skate op script.setPath . --scene MainScene --entity Player --path Assets/Scripts/CoinCollector.kts
skate op script.editProperties . --scene MainScene --entity Player --properties '{"pickupRadius": "1.5"}'
```

Another script (the HUD) listens with `ctx.events.on("score.changed") { s -> ... }` and shows the value through
a string key (`skate-game-ui`). Write the script file directly or with `script.save`; both are fine for scripts.

## Patterns

- **Find once, use often**: look entities up in `onCreate` when they never change; `ctx.scene.find` walks the
  scene.
- **Moving things**: set `transform.position` for objects without a Rigid Body; for one with a Rigid Body,
  `Kinematic` ones too, set `linearVelocity` (or `teleport`) in `onFixedUpdate`: its position is overwritten.
- **Fixed steps**: a frame can have several `onFixedUpdate` calls or none, so read `wasActionPressed` in
  `onUpdate` and keep the result in a top-level `var` for the next fixed step.
- **Timers**: count `dt` down in a top-level `var`, or compare against `ctx.time.elapsed`.
- **Game state machine**: an `Int` or enum in a top-level `var`, a `when` in `onUpdate`.
- **Engine events**: AI scripts receive `ai.state_changed` and `ai.target_spotted` through `ctx.events.on`.
- **Repeatable runs**: use `ctx.random` (seeded), never `kotlin.random.Random` or `Math.random()`.

## Letting players rebind controls

`ctx.controls` lists the actions, waits for a press and rebinds; the choice is kept for the next run and
`{action:<id>}` texts follow at once. The press triggers nothing else; Escape and gamepad Start cancel (null).

```kotlin
ctx.controls.listen(timeout = 5f) { pressed ->
    if (pressed != null) ctx.controls.rebind("jump", pressed.code, onConflict = "swap")
}
```

`rebind` replaces the action's binding on the same device (or its `slot`), `conflicts` names the other actions using
a binding, `add` and `remove(action, slot)` change how many it has, `reset`/`resetAll` give the project's bindings
back. An input the action already has in another slot is refused (false); with "swap" the two slots trade.

## Skills, stats, quests and achievements

A game declares its skill trees in `Assets/Data/game.skills` (`skills.define`, or the Skills window) and its quests in
`Assets/Data/game.quests`. An entity has skills through a Skills component and the stats they change through a Stats
component (`skate-scenes`). The engine applies the bonuses of passive skills, takes the cost of active ones and runs
their cooldowns; what an active skill does is your script, in `onActivated`:

```lua
function onCreate(ctx)
  ctx.skills.onActivated(function(skill, rank)
    if skill == "dash" then ctx.entity.getComponent("RigidBody").linearVelocity = { x = 0, y = 0, z = -8 * rank } end
  end)
end

function onUpdate(ctx, dt)
  if ctx.input.wasActionPressed("game.learn") and not ctx.skills.unlock("dash") then
    ctx.log.info("no dash: " .. ctx.skills.canUnlock("dash"))
  end
end
```

`addXp` and `addPoints` pay the player, and so does a quest whose reward has the kind `xp` or `skillPoints`.
Any other kind is yours to pay, in one script: `ctx.quests.rewards(id)` lists the rewards of a quest.

```lua
function onCreate(ctx)
  ctx.quests.onCompleted(function(quest)
    for _, reward in ipairs(ctx.quests.rewards(quest)) do
      if reward.kind == "currency" then ctx.currency.add(reward.id, reward.amount) end
    end
  end)
end
```

An achievement panel shows `ctx.achievements.progress(id)` over `ctx.achievements.goal(id)`: never write the goal in the
script. `ctx.skills`, `ctx.stats`, `ctx.quests` and `ctx.achievements` have the same names in Kotlin, Lua and TypeScript.

## Replays and highlight videos

A scene whose root has a Replay component records its last seconds. `ctx.replay.open()` shows the Replay screen;
`export` saves a clip as a video in the player's videos folder, without a screen:

```kotlin
if (ctx.replay.isAvailable && ctx.replay.canExport) {
    ctx.replay.export(start = ctx.replay.seconds - 10f) { video ->
        ctx.log.info(if (video.ok) video.name else video.code)
    }
}
```

The game stands still during a replay or an export: no `onUpdate`, only events and these callbacks. `code` says why
there is no video: `no_replay`, `unsupported` (headless runs too), `busy`, `invalid_preset`, `invalid_clip`,
`not_enough_space`, `disk_full`, `cancelled` or `failed`. In Lua and TypeScript the options are one table or object:
`ctx.replay.export({start = 5, preset = "small"}, onDone)`.

## Lua and TypeScript

Same lifecycle names (`onCreate(ctx)`, `onUpdate(ctx, dt)`...) and the same `ctx`; components are looked up by name,
`ctx.entity.component("RigidBody")`, instead of by Kotlin class. Parameters are declared with `-- @param` in
Lua and `// @param` in TypeScript. The desktop engine loads TypeScript; prefer Kotlin for a game
that also ships on Android.

## Common mistakes

- Reading raw keys (`ctx.input.isKeyDown(32)`) instead of actions: the gamepad and rebinding stop working.
- Text the player sees written in the script: use a string key (`skate-project`).
- Keeping state in a top-level `var` that must survive a hot reload: put it in `ctx.state`.
- Calling a member that is not in `references/script-api.md`: the script fails to compile.
- Setting a dynamic body's position every frame: set its velocity instead.
- Not reading the log: compile and runtime errors of scripts are logged there (`AGENTS.md`, "How to work").

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
- [`references/script-api.md`](references/script-api.md): Script API
