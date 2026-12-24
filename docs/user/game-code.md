# Game code (`Code/`)

A Skate project can carry its own code in a `Code/` folder at the project root, beside `Assets/`. You need no JDK and
no Gradle: the editor compiles it with the Kotlin compiler it ships. The folder holds two kinds of files:

| Files | What they are | When they run |
|---|---|---|
| `*.kt` | The project's **game module**: Kotlin classes for your own components, systems and rules. | Compiled when the project opens and 300 ms after each save. Components are known at once (edit mode); systems run only in Play and in the exported game. |
| `*.kts`, `*.lua`, `*.ts` | **Project scripts**: they register data components, systems, options and event handlers through `hooks`. | Loaded when the project opens, after the module. |

Per-object scripts stay in `Assets/Scripts` (see [the scripting API](../scripting-api.md)). `Code/` is for code
that belongs to the whole game, not to one object.

The Feature Showcase template has a working example of each: open a new Feature Showcase project, click **Surfaces**
in the area legend and press Play. Its files are quoted below.

## The game module (Kotlin)

A module is a set of `.kt` files with **one** `GameModule` (a class or `object`). It registers what it adds:

```kotlin
package showcase

@Serializable
class Spinner(var degreesPerSecond: Float = 90f) : Component()

class SpinnerSystem : System() {
    private val spinners = query(Spinner::class, Transform::class)
    var speed = 1f

    override fun update(dt: Float) {
        spinners.forEach { entity ->
            val spinner = entity.getComponent<Spinner>() ?: return@forEach
            val rotation = entity.getComponent<Transform>()?.rotation ?: return@forEach
            rotation.y = (rotation.y + spinner.degreesPerSecond * speed * dt) % 360f
        }
    }
}

object ShowcaseGame : GameModule {
    override fun register(hooks: GameHooks) = hooks.component { Spinner() }

    override fun install(engine: Engine, hooks: EngineHooks) {
        val spinners = SpinnerSystem()
        hooks.system(spinners)
        hooks.option(GameOption("showcase.spin", listOf("slow", "normal", "fast"), "normal", { "showcase.spin.$it" }) { value ->
            spinners.speed = mapOf("slow" to 0.25f, "normal" to 1f, "fast" to 4f)[value] ?: 1f
        })
    }
}
```

- **`register(hooks: GameHooks)`** runs once, when the project opens: `component` (a `@Serializable` component; it
  saves with the scene, appears in **Add Component** and in Properties), `actionPreset`, `itemSet`,
  `predictionModel`.
- **`install(engine, hooks: EngineHooks)`** runs each time the game starts (Play in the editor, the exported game):
  `system` (ordered by its `phase`, `runsAfter` and `runsBefore`), `option` (a pause menu button that cycles through
  values; its label is the string key `labelKey(value)` of your game string tables, and the choice is saved with the
  game settings), and `on<SomeEvent> { }` for engine events.
- You never write cleanup. Everything is released when Play stops, when the code reloads, and when the project closes.
- The module can use the whole public engine (`:engine-runtime`: ECS, components, systems, events, math with JOML,
  kotlinx-serialization). Editor classes and the native backends (LWJGL, Bullet, ImGui, LuaJ) are not available.

**In the editor.** In the **Project** window, right-click and choose **New Code File > Module / Component / System**
to start from a template that compiles. The status bar shows **Compiling Code/…**, then **Code/ ready**, or a red error
count. Click it to open the Console's **Code** tab; click an error to open the file at that line. When a compile fails,
the last good code keeps running. When it succeeds, even during Play, the components keep their field values and the
systems start again.

**Missing types.** A scene can hold a component whose class is not compiled (yet): the code has an error, or a class
was renamed. The scene still opens; the component shows as **Missing type showcase.Spinner (fix Code/ to restore)**
with its saved values, saves back unchanged, and comes back as soon as the code compiles again.

**Errors in Play.** A system that throws is disabled until the next Play or reload. Its error, with the file and
line, goes to the Code tab. The game keeps running.

## Project scripts (Lua, Kotlin script, TypeScript)

A project script defines `register(hooks)` (Lua: a global function; TypeScript: an exported function; Kotlin script:
`onRegister { hooks -> }`). The showcase's `Code/Coins.lua`:

```lua
function register(hooks)
  hooks.component("Coin", { value = 1, radius = 0.9 })

  local total = 0
  hooks.system("showcase.coins", { "Coin" }, function(ctx, dt)
    for _, coin in ipairs(ctx.entities) do
      local data = coin.data("Coin")
      -- … when the skater reaches it:
      if ctx.scene.destroy(coin) then
        total = total + data.value
        local text = ctx.scene.find("CoinLabel").getComponent("UiText")
        text.args = { tostring(total), "3" }
        text.visible = true
      end
    end
  end)
end
```

- **`component(name, fields)`**: a data-only component. Each field's default gives its type: number, bool, string or
  vector (`{x, y, z}`). Objects carry it as `script:Coin`; it appears in **Add Component** with a generic inspector,
  and scripts read and write it with `entity.data("Coin")`. Use the Kotlin module for components with behaviour.
- **`system(name, requires, phase, update)`**: called each frame (`update`, `fixedUpdate` or `lateUpdate`) with the
  entities that have every component in `requires` (`ctx.entities`), plus `ctx.scene`, `ctx.time`, `ctx.input`,
  `ctx.log` and `ctx.events`.
- **`option(id, values, default, labelKey, onChange)`**, **`actionPreset(id, actions)`**, **`itemSet(id, paths)`**.
- **`on(event, handler)`**: an engine event by name (see below).
- Each call returns false, and the console says why, when it is refused (a name the engine or another script already
  holds). A script that fails disables only itself and releases what it registered.

## Engine events

Every gameplay event reaches scripts under its name: `trick.completed` `{trickName, score, style}`,
`swim.breath` `{body, fraction, warning}`, `interaction.focus` `{interactor, target, promptKey}`, `inventory.added`,
`gameplay.hit`, `weapon.impact` `{source, weaponId, target, point, normal, surface}` (a bullet met something),
`weapon.flash` `{source, point, radius, seconds}` (a flash bang went off),
`gameplay.exploded` `{source, attacker, point, normal, surface, radius}`, … Entity scripts get them with
`ctx.events.on(name)`, project scripts with `hooks.on(name)`, and the Kotlin module with
`hooks.on<TrickCompleted> { }`. The showcase's trick label (`Assets/Scripts/ShowcaseHud.kts`):

```kotlin
ctx.events.on("trick.completed") { payload ->
    val trick = (payload as? Map<*, *>)?.get("trickName") as? String ?: return@on
    label(ctx, "TrickLabel")?.apply {
        key = trick          // "trick.kickflip": the game string table has its text in every language
        visible = true
    }
}
```

## Export

The desktop export compiles `Code/` and packs the module and the project scripts with the game. **A compile error in
`Code/*.kt` stops the export**, because the scenes need the module's component types; a failing script is only
skipped. Android support for the module is in progress.

## Command line

`skate op code.build --project <dir>` compiles `Code/` and exits non-zero on errors (`path:line:column: message`), so a
game repository's CI needs no Gradle; `skate op code.status` lists the module, its components and systems, and the
project scripts with their state. Both are also MCP tools.

## Current limits

- One module per project; no Maven libraries; no incremental compile (a small `Code/` recompiles in under a second,
  the first compile after starting the editor takes about 5 seconds).
- The editor reloads `Code/` when a `.kt` file changes. A change to a project script alone is picked up at the next
  `.kt` save or when the project is reopened.
- Code that loops forever freezes the game, as it would in any engine.
