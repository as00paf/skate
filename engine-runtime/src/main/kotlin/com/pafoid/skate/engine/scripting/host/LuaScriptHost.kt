package com.pafoid.skate.engine.scripting.host

import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptAi
import com.pafoid.skate.engine.scripting.api.ScriptAiStateChange
import com.pafoid.skate.engine.scripting.api.ScriptAiTargetSpotted
import com.pafoid.skate.engine.scripting.api.ScriptAnimationEvent
import com.pafoid.skate.engine.scripting.api.ScriptAnimator
import com.pafoid.skate.engine.scripting.api.ScriptBreak
import com.pafoid.skate.engine.scripting.api.ScriptCollision
import com.pafoid.skate.engine.scripting.api.ScriptContact
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptEvents
import com.pafoid.skate.engine.scripting.api.ScriptGame
import com.pafoid.skate.engine.scripting.api.ScriptHealth
import com.pafoid.skate.engine.scripting.api.ScriptHooks
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.api.ScriptLog
import com.pafoid.skate.engine.scripting.api.ScriptMaterial
import com.pafoid.skate.engine.scripting.api.ScriptNavAgent
import com.pafoid.skate.engine.scripting.api.ScriptNavPath
import com.pafoid.skate.engine.scripting.api.ScriptRandomStream
import com.pafoid.skate.engine.scripting.api.ScriptRenderer
import com.pafoid.skate.engine.scripting.api.ScriptRigidBody
import com.pafoid.skate.engine.scripting.api.ScriptSaves
import com.pafoid.skate.engine.scripting.api.ScriptScatterItem
import com.pafoid.skate.engine.scripting.api.ScriptScene
import com.pafoid.skate.engine.scripting.api.ScriptStatChange
import com.pafoid.skate.engine.scripting.api.ScriptSystemContext
import com.pafoid.skate.engine.scripting.api.ScriptTime
import com.pafoid.skate.engine.scripting.api.ScriptTransform
import com.pafoid.skate.engine.scripting.api.ScriptUiButton
import com.pafoid.skate.engine.scripting.api.ScriptUiClick
import com.pafoid.skate.engine.scripting.api.ScriptUiElement
import com.pafoid.skate.engine.scripting.api.ScriptUiFocusChange
import com.pafoid.skate.engine.scripting.api.ScriptUiProgressBar
import com.pafoid.skate.engine.scripting.api.ScriptUiSlider
import com.pafoid.skate.engine.scripting.api.ScriptUiSliderChange
import com.pafoid.skate.engine.scripting.api.ScriptUiText
import com.pafoid.skate.engine.scripting.api.ScriptUiTextInput
import com.pafoid.skate.engine.scripting.api.ScriptUiTextSubmit
import com.pafoid.skate.engine.scripting.api.ScriptVehicle
import com.pafoid.skate.engine.scripting.api.ScriptWheel
import com.pafoid.skate.engine.scripting.api.ScriptWorldText
import com.pafoid.skate.engine.scripting.completion.ApiCompletionProvider
import com.pafoid.skate.engine.scripting.completion.CompletionProvider
import com.pafoid.skate.engine.scripting.completion.LanguageProfiles
import com.pafoid.skate.engine.utils.Hashing
import org.joml.Quaternionf
import org.joml.Quaternionfc
import org.joml.Vector3f
import org.luaj.vm2.Globals
import org.luaj.vm2.LoadState
import org.luaj.vm2.LuaBoolean
import org.luaj.vm2.LuaDouble
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.compiler.LuaC
import org.luaj.vm2.lib.BaseLib
import org.luaj.vm2.lib.Bit32Lib
import org.luaj.vm2.lib.PackageLib
import org.luaj.vm2.lib.StringLib
import org.luaj.vm2.lib.TableLib
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.jse.JseMathLib
import java.io.File

/**
 * Lua host on LuaJ. Scripts define global `onCreate/onUpdate/onFixedUpdate/onDestroy(ctx[, dt])` functions, and
 * `onCollisionEnter(ctx, hit)`, `onCollisionExit/onTriggerEnter/onTriggerExit(ctx, other)`.
 * The Lua environment is sandboxed: no io, os, debug, luajava, require, dofile or loadfile, and no Java
 * objects are ever handed to scripts (only tables and closures), so reflection is unreachable.
 */
class LuaScriptHost : ScriptHost {
    override val language = ScriptLanguage.LUA
    override val fileExtensions = ScriptLanguage.LUA.extensions

    @Volatile
    var compilations = 0
        private set

    private val cache = HashMap<String, String>()

    override val completionProvider: CompletionProvider by lazy { ApiCompletionProvider(LanguageProfiles.LUA) }

    override fun load(source: ScriptSource): ScriptLoadResult = compile(source, useCache = true)

    override fun reload(source: ScriptSource): ScriptLoadResult = compile(source, useCache = false)

    private fun compile(source: ScriptSource, useCache: Boolean): ScriptLoadResult {
        val key = source.path + "\u0000" + Hashing.sha256(source.text)
        return try {
            synchronized(cache) {
                if (!useCache || key !in cache) {
                    compilations++
                    newGlobals().load(source.text, chunkName(source.path))
                    cache[key] = source.text
                }
            }
            ScriptLoadResult.Success(object : ScriptFactory {
                override fun instantiate(): Script = LuaScript(source.path, source.text)
            })
        } catch (e: LuaError) {
            ScriptLoadResult.Failure(listOf(toError(source.path, e)))
        } catch (t: Throwable) {
            ScriptLoadResult.Failure(listOf(ScriptError(source.path, null, null, t.message ?: t.toString(), t)))
        }
    }

    override fun close() = synchronized(cache) { cache.clear() }

    @Suppress("TooManyFunctions")
    private class LuaScript(private val path: String, private val text: String) : Script {
        private val globals = newGlobals()
        private var wrapped: LuaTable? = null

        init {
            guard(path) { globals.load(text, chunkName(path)).call() }
        }

        private fun wrapper(ctx: ScriptContext): LuaTable = wrapped ?: LuaContextWrapper.wrap(ctx).also { wrapped = it }

        private fun invoke(name: String, ctx: ScriptContext, arg: () -> LuaValue? = { null }) {
            val fn = globals.get(name)
            if (!fn.isfunction()) return
            guard(path) {
                val value = arg()
                if (value == null) fn.call(wrapper(ctx)) else fn.call(wrapper(ctx), value)
            }
        }

        override fun onCreate(ctx: ScriptContext) = invoke("onCreate", ctx)
        override fun onUpdate(ctx: ScriptContext, dt: Float) =
            invoke("onUpdate", ctx) { LuaValue.valueOf(dt.toDouble()) }
        override fun onFixedUpdate(ctx: ScriptContext, dt: Float) =
            invoke("onFixedUpdate", ctx) { LuaValue.valueOf(dt.toDouble()) }
        override fun onDestroy(ctx: ScriptContext) = invoke("onDestroy", ctx)
        override fun onCollisionEnter(ctx: ScriptContext, collision: ScriptCollision) =
            invoke("onCollisionEnter", ctx) { LuaContextWrapper.value(collision) }
        override fun onCollisionExit(ctx: ScriptContext, other: ScriptEntity) =
            invoke("onCollisionExit", ctx) { LuaContextWrapper.value(other) }
        override fun onTriggerEnter(ctx: ScriptContext, other: ScriptEntity) =
            invoke("onTriggerEnter", ctx) { LuaContextWrapper.value(other) }
        override fun onTriggerExit(ctx: ScriptContext, other: ScriptEntity) =
            invoke("onTriggerExit", ctx) { LuaContextWrapper.value(other) }

        override fun onRegister(hooks: ScriptHooks) {
            val fn = globals.get("register")
            if (fn.isfunction()) guard(path) { fn.call(LuaContextWrapper.hooks(hooks) { guard(path, it) }) }
        }
    }
}

private fun chunkName(path: String) = File(path).name

private fun newGlobals(): Globals {
    val g = Globals()
    g.load(BaseLib())
    g.load(PackageLib())
    g.load(Bit32Lib())
    g.load(TableLib())
    g.load(StringLib())
    g.load(JseMathLib())
    LoadState.install(g)
    LuaC.install(g)
    for (name in listOf("dofile", "loadfile", "require", "package", "collectgarbage")) g.set(name, LuaValue.NIL)
    return g
}

private val LOCATION = Regex("^(?:\\[string \"(.*?)\"]|(.*?)):(\\d+):?\\s*(.*)$", RegexOption.DOT_MATCHES_ALL)

private fun toError(path: String, e: LuaError): ScriptError {
    val raw = e.message ?: "Lua error"
    val m = LOCATION.find(raw.lineSequence().first())
    return if (m != null) {
        ScriptError(path, m.groupValues[3].toInt(), null, m.groupValues[4].ifBlank { raw })
    } else {
        ScriptError(path, null, null, raw)
    }
}

private inline fun <T> guard(path: String, block: () -> T): T = try {
    block()
} catch (e: LuaError) {
    val err = toError(path, e)
    throw ScriptExecutionException(err.message, path, err.line)
}

internal object LuaContextWrapper {
    fun wrap(c: ScriptContext): LuaTable {
        val ctx = LuaTable()
        ctx.set("entity", entity(c.entity))
        ctx.set("scene", sceneTable(c.scene))
        ctx.set("input", inputTable(c.input))
        ctx.set("physics", LuaTable().apply {
            set("gravity", vectorProxy(c.physics.gravity))
            fn("raycast") { a ->
                c.physics.raycast(toVector(a.arg(1)), toVector(a.arg(2)))?.let { num(it.toDouble()) } ?: LuaValue.NIL
            }
            fn("raycastHit") { a ->
                c.physics.raycastHit(toVector(a.arg(1)), toVector(a.arg(2)))?.let { hit ->
                    LuaTable().apply {
                        set("entity", hit.entity?.let { entity(it) } ?: LuaValue.NIL)
                        set("point", vectorProxy(hit.point))
                        set("normal", vectorProxy(hit.normal))
                        set("distance", num(hit.distance.toDouble()))
                    }
                } ?: LuaValue.NIL
            }
            fn("overlapBox") { a ->
                val yaw = if (a.isnil(3)) 0f else a.checkdouble(3).toFloat()
                list(c.physics.overlapBox(toVector(a.arg(1)), toVector(a.arg(2)), yaw).map { entity(it) })
            }
        })
        ctx.set("events", eventsTable(c.events))
        ctx.set("navigation", LuaTable().apply {
            fn("findPath") { a -> navPath(c.navigation.findPath(toVector(a.arg(1)), toVector(a.arg(2)))) }
            fn("nearestWalkable") { a ->
                val max = if (a.isnil(2)) 2f else a.checkdouble(2).toFloat()
                c.navigation.nearestWalkable(toVector(a.arg(1)), max)?.let { vectorProxy(it) } ?: LuaValue.NIL
            }
            fn("isWalkable") { a -> bool(c.navigation.isWalkable(toVector(a.arg(1)))) }
        })
        ctx.set("time", timeTable(c.time))
        ctx.set("log", logTable(c.log))
        ctx.set("properties", LuaTable().apply { c.properties.forEach { (k, v) -> set(k, LuaValue.valueOf(v)) } })
        ctx.set("state", LuaTable().apply {
            fn("get") { a -> toLua(c.state[a.checkjstring(1)]) }
            fn("set") { a -> c.state[a.checkjstring(1)] = fromLua(a.arg(2)); LuaValue.NIL }
        })
        ctx.set("random", randomTable(c.random, object : LuaTable() {
            override fun get(key: LuaValue): LuaValue =
                if (key.tojstring() == "seed") num(c.random.seed.toDouble()) else super.get(key)
        }).apply {
            fn("stream") { a -> randomTable(c.random.stream(a.checkjstring(1))) }
            fn("reseed") { a -> c.random.reseed(a.checklong(1)); LuaValue.NIL }
        })
        ctx.set("reloadCount", LuaValue.valueOf(c.reloadCount))
        ctx.set("saves", savesTable(c.saves))
        ctx.set("game", gameTable(c.game))
        ctx.set("leaderboards", LuaLeaderboards.table(c.leaderboards))
        ctx.set("controls", LuaControls.table(c.controls))
        ctx.set("replay", LuaReplay.table(c.replay))
        ctx.set("net", luaNet.table(c.net))
        ctx.set("stats", progression.stats(c.stats))
        ctx.set("quests", progression.quests(c.quests))
        ctx.set("skills", progression.skills(c.skills))
        economy.addTo(ctx, c)
        return ctx
    }

    /** `ctx.saves`; its `data` map as get/set/remove, like `ctx.state`. A table with x, y and z is kept as a vector. */
    private fun savesTable(saves: ScriptSaves): LuaTable = LuaTable().apply {
        fn("save") { a -> bool(saves.save(a.checkjstring(1))) }
        fn("load") { a -> bool(saves.load(a.checkjstring(1))) }
        fn("exists") { a -> bool(saves.exists(a.checkjstring(1))) }
        fn("slots") { list(saves.slots().map { LuaValue.valueOf(it) }) }
        fn("delete") { a -> bool(saves.delete(a.checkjstring(1))) }
        fn("get") { a -> toLua(saves.data[a.checkjstring(1)]) }
        fn("set") { a ->
            val value = a.arg(2)
            saves.data[a.checkjstring(1)] = if (value.istable() && isVector(value)) toVector(value) else fromLua(value)
            LuaValue.NIL
        }
        fn("remove") { a -> saves.data.remove(a.checkjstring(1)); LuaValue.NIL }
    }

    /**
     * The `hooks` table of a project script's `register(hooks)`. Callbacks it stores (systems, options, handlers) run
     * later, outside `register`, so each call goes through [guard] to report the script's file and line.
     */
    /** [v] as scripts see it: script types become tables, maps tables, vectors vector proxies. */
    fun value(v: Any?): LuaValue = toLua(v)

    fun hooks(h: ScriptHooks, guard: (() -> Unit) -> Unit): LuaTable = LuaTable().apply {
        fn("component") { a ->
            val replicated = if (a.arg(3).istable()) strings(a.checktable(3)) else emptyList()
            bool(h.component(a.checkjstring(1), fields(a.checktable(2)), replicated))
        }
        fn("system") { a ->
            val name = a.checkjstring(1)
            val requires = strings(a.checktable(2))
            val (phase, fn) = if (a.arg(3).isfunction()) "update" to a.checkfunction(3) else a.checkjstring(3) to a.checkfunction(4)
            bool(h.system(name, requires, phase) { c, dt -> guard { fn.call(systemContext(c), num(dt.toDouble())) } })
        }
        fn("actionPreset") { a ->
            val t = a.checktable(2)
            val actions = (1..t.length()).map { i ->
                val action = t.get(i).checktable()
                h.action(action.get("id").checkjstring(), ints(action.get("keys")), ints(action.get("buttons")), ints(action.get("axes")))
            }
            bool(h.actionPreset(a.checkjstring(1), actions))
        }
        fn("itemSet") { a -> bool(h.itemSet(a.checkjstring(1), strings(a.checktable(2)))) }
        fn("option") { a ->
            val fn = a.checkfunction(5)
            bool(h.option(a.checkjstring(1), strings(a.checktable(2)), a.checkjstring(3), a.checkjstring(4)) { v ->
                guard { fn.call(LuaValue.valueOf(v)) }
            })
        }
        fn("on") { a ->
            val fn = a.checkfunction(2)
            h.on(a.checkjstring(1)) { payload -> guard { fn.call(toLua(payload)) } }
            LuaValue.NIL
        }
    }

    /** What a project script system gets: `ctx.entities`, `scene`, `time`, `input`, `log` and `events`. */
    private fun systemContext(c: ScriptSystemContext): LuaTable = LuaTable().apply {
        set("entities", list(c.entities.map { entity(it) }))
        set("scene", sceneTable(c.scene))
        set("time", timeTable(c.time))
        set("input", inputTable(c.input))
        set("log", logTable(c.log))
        set("events", eventsTable(c.events))
    }

    private fun strings(t: LuaTable): List<String> = (1..t.length()).map { t.get(it).checkjstring() }

    private fun ints(v: LuaValue): List<Int> = if (v.isnil()) emptyList() else v.checktable().let { t -> (1..t.length()).map { t.get(it).checkint() } }

    private fun fields(t: LuaTable): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        var k = LuaValue.NIL
        while (true) {
            val next = t.next(k)
            k = next.arg1()
            if (k.isnil()) break
            out[k.tojstring()] = fieldValue(next.arg(2))
        }
        return out
    }

    /** A script component field's value: number, bool, string, or a vector table (`{x=, y=, z=}`). */
    private fun fieldValue(v: LuaValue): Any? = when {
        v.isnil() -> null
        v.isboolean() -> v.toboolean()
        v.isnumber() -> v.todouble()
        v.isstring() -> v.tojstring()
        v.istable() -> mapOf("x" to v.get("x").optdouble(Double.NaN), "y" to v.get("y").optdouble(Double.NaN), "z" to v.get("z").optdouble(Double.NaN))
        else -> v.tojstring()
    }

    /** `entity.data("Coin")`: reads and writes the live component; vectors are live proxies. */
    private fun dataTable(values: MutableMap<String, Any?>): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (val v = values[key.tojstring()]) {
            is Vector3f -> vectorProxy(v)
            else -> toLua(v)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            values[key.tojstring()] = fieldValue(value)
        }
    }

    private fun sceneTable(scene: ScriptScene): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "name" -> LuaValue.valueOf(scene.name)
            "clouds" -> gameplayFacades.wrap(scene.clouds) ?: LuaValue.NIL
            else -> super.get(key)
        }
    }.apply {
        fn("find") { a -> scene.find(a.checkjstring(1))?.let { entity(it) } ?: LuaValue.NIL }
        fn("findAll") { a -> list(scene.findAll(a.checkjstring(1)).map { entity(it) }) }
        fn("destroy") { a -> bool((a.arg(1) as? EntityTable)?.let { scene.destroy(it.entity) } ?: false) }
        fn("load") { a -> bool(scene.load(a.checkjstring(1))) }
        fn("restart") { bool(scene.restart()) }
        fn("preload") { a ->
            val onReady = a.arg(2).takeIf { it.isfunction() }
            preloadTable(scene.preload(a.strings(1)) { onReady?.call(preloadTable(it)) })
        }
        fn("spawn") { a ->
            val spawned = scene.spawn(a.checkjstring(1), optVector(a.arg(2)), (a.arg(3) as? EntityTable)?.entity)
            spawned?.let { entity(it) } ?: LuaValue.NIL
        }
        fn("spawnPrimitive") { a ->
            val parent = (a.arg(3) as? EntityTable)?.entity
            val body = a.optjstring(4, "static")
            val spawned = scene.spawnPrimitive(a.checkjstring(1), optVector(a.arg(2)), parent, body)
            spawned?.let { entity(it) } ?: LuaValue.NIL
        }
    }

    private fun inputTable(input: ScriptInput): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "playerCount" -> LuaValue.valueOf(input.playerCount)
            "isConnected" -> bool(input.isConnected)
            else -> super.get(key)
        }
    }.apply {
        fn("isKeyDown") { a -> bool(input.isKeyDown(a.checkint(1))) }
        fn("isKeyPressed") { a -> bool(input.isKeyPressed(a.checkint(1))) }
        fn("isKeyReleased") { a -> bool(input.isKeyReleased(a.checkint(1))) }
        fn("isMouseButtonDown") { a -> bool(input.isMouseButtonDown(a.checkint(1))) }
        fn("action") { a -> num(input.action(a.checkjstring(1)).toDouble()) }
        fn("isActionDown") { a -> bool(input.isActionDown(a.checkjstring(1))) }
        fn("wasActionPressed") { a -> bool(input.wasActionPressed(a.checkjstring(1))) }
        fn("pushContext") { a ->
            val handle = if (a.isnil(2) && a.isnil(3)) {
                input.pushContext(a.checkjstring(1))
            } else {
                input.pushContext(a.checkjstring(1), a.optint(2, 0), a.optjstring(3, "consume"))
            }
            LuaValue.valueOf(handle)
        }
        fn("popContext") { a -> bool(input.popContext(a.checkint(1))) }
        fn("player") { a -> inputTable(input.player(a.checkint(1))) }
    }

    private fun eventsTable(events: ScriptEvents): LuaTable = LuaTable().apply {
        fn("on") { a ->
            val name = a.checkjstring(1)
            val handler = a.checkfunction(2)
            events.on(name) { payload -> handler.call(toLua(payload)) }
            LuaValue.NIL
        }
        fn("emit") { a -> events.emit(a.checkjstring(1), fromLua(a.arg(2))); LuaValue.NIL }
        fn("publishNoise") { a -> events.publishNoise(toVector(a.arg(1)), a.checkdouble(2).toFloat()); LuaValue.NIL }
    }

    private fun timeTable(time: ScriptTime): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "deltaTime" -> num(time.deltaTime.toDouble())
            "fixedDeltaTime" -> num(time.fixedDeltaTime.toDouble())
            "elapsed" -> num(time.elapsed.toDouble())
            else -> super.get(key)
        }
    }

    private fun logTable(log: ScriptLog): LuaTable = LuaTable().apply {
        fn("info") { a -> log.info(a.tojstring(1)); LuaValue.NIL }
        fn("warn") { a -> log.warn(a.tojstring(1)); LuaValue.NIL }
        fn("error") { a -> log.error(a.tojstring(1)); LuaValue.NIL }
    }

    private fun randomTable(r: ScriptRandomStream, into: LuaTable = LuaTable()): LuaTable = into.apply {
        fn("nextInt") { a -> LuaValue.valueOf(if (a.narg() >= 2) r.nextInt(a.checkint(1), a.checkint(2)) else r.nextInt(a.checkint(1))) }
        fn("nextFloat") { num(r.nextFloat().toDouble()) }
        fn("range") { a -> num(r.range(a.checkdouble(1).toFloat(), a.checkdouble(2).toFloat()).toDouble()) }
        fn("chance") { a -> bool(r.chance(a.checkdouble(1).toFloat())) }
    }

    /**
     * An entity's Lua table; keeps the entity so `scene.destroy` can take the table back. Lua sees a plain table whose
     * `active`, `visible` (read and write), `parent` and `children` (read, a 1-based list) are live.
     */
    private class EntityTable(val entity: ScriptEntity) : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "active" -> LuaBoolean.valueOf(entity.active)
            "visible" -> LuaBoolean.valueOf(entity.visible)
            "parent" -> entity.parent?.let { LuaContextWrapper.entity(it) } ?: LuaValue.NIL
            "children" -> LuaTable().apply {
                entity.children.forEachIndexed { i, child -> set(i + 1, LuaContextWrapper.entity(child)) }
            }
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "active" -> entity.active = value.checkboolean()
                "visible" -> entity.visible = value.checkboolean()
                else -> super.set(key, value)
            }
        }
    }

    /** `ctx.net`: entities, inputs, vectors and payloads as everywhere else in the Lua API. */
    private val luaNet = LuaNet(
        entity = { entity(it) },
        unwrap = { (it as? EntityTable)?.entity },
        input = { inputTable(it) },
        vector = ::optVector,
        value = ::toLua,
    )

    private val progression = LuaProgressionFacades { (it as? EntityTable)?.entity }

    private val economy = LuaEconomyFacades { entity(it) }

    /** Ragdoll, particle emitter, audio source, follow camera and mount rider tables. */
    private val gameplayFacades = LuaGameplayFacades({ entity(it) }, { (it as? EntityTable)?.entity })

    private fun entity(e: ScriptEntity): LuaTable = EntityTable(e).apply {
        set("id", LuaValue.valueOf(e.id))
        set("transform", transformTable(e.transform))
        set("name", LuaValue.valueOf(e.name))
        fn("getName") { LuaValue.valueOf(e.name) }
        fn("setName") { a -> e.name = a.checkjstring(1); LuaValue.NIL }
        fn("hasComponent") { a -> bool(e.component(a.checkjstring(1)) != null) }
        fn("data") { a -> e.data(a.checkjstring(1))?.let { dataTable(it) } ?: LuaValue.NIL }
        fn("setParent") { a -> bool(setParent(e, a)) }
        fn("getComponent") { a -> componentTable(e.component(a.checkjstring(1))) }
    }

    /**
     * `entity.transform`: position, rotation (Euler degrees) and scale are live vectors; `orientation` reads a fresh
     * {x, y, z, w} copy, and assigning it or calling `setOrientation(q)` sets the rotation from a quaternion.
     */
    private fun transformTable(t: ScriptTransform): LuaTable = object : LuaTable() {
        init {
            super.set(LuaValue.valueOf("position"), vectorProxy(t.position))
            super.set(LuaValue.valueOf("rotation"), vectorProxy(t.rotation))
            super.set(LuaValue.valueOf("scale"), vectorProxy(t.scale))
            fn("setOrientation") { a -> t.setOrientation(toQuaternion(a.arg(1))); LuaValue.NIL }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "orientation" -> quaternionTable(t.orientation)
            "worldPosition" -> vectorProxy(t.worldPosition)
            "worldOrientation" -> quaternionTable(t.worldOrientation)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            if (key.tojstring() == "orientation") t.setOrientation(toQuaternion(value)) else super.set(key, value)
        }
    }

    private fun quaternionTable(q: Quaternionfc): LuaTable = LuaTable().apply {
        set("x", num(q.x().toDouble()))
        set("y", num(q.y().toDouble()))
        set("z", num(q.z().toDouble()))
        set("w", num(q.w().toDouble()))
    }

    private fun toQuaternion(v: LuaValue): Quaternionf = Quaternionf(
        v.get("x").checkdouble().toFloat(), v.get("y").checkdouble().toFloat(),
        v.get("z").checkdouble().toFloat(), v.get("w").checkdouble().toFloat(),
    )

    /** The Lua table of a component facade; nil for an unknown or missing one. */
    private fun componentTable(comp: Any?): LuaValue = when (comp) {
        is ScriptRigidBody -> rigidBody(comp)
        is ScriptVehicle -> vehicle(comp)
        is ScriptScatterItem -> scatterItem(comp)
        is ScriptNavAgent -> navAgent(comp)
        is ScriptAi -> ai(comp)
        is ScriptHealth -> health(comp)
        is ScriptAnimator -> animator(comp)
        is ScriptMaterial -> material(comp)
        is ScriptRenderer -> renderer(comp)
        is ScriptWorldText -> worldText(comp)
        else -> uiTable(comp) ?: gameplayFacades.wrap(comp) ?: LuaValue.NIL
    }

    private fun uiTable(comp: Any?): LuaTable? = when (comp) {
        is ScriptUiText -> uiText(comp)
        is ScriptUiElement -> uiElement(comp)
        is ScriptUiTextInput -> uiTextInput(comp)
        is ScriptUiButton -> uiButton(comp)
        is ScriptUiSlider -> uiSlider(comp)
        is ScriptUiProgressBar -> uiProgressBar(comp)
        else -> null
    }

    /** `labelKey` and `labelArgs` (a 1-based list of strings, `@key` args localized) read and write the label. */
    private fun uiButton(b: ScriptUiButton): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "labelKey" -> LuaValue.valueOf(b.labelKey)
            "labelArgs" -> list(b.labelArgs.map { LuaValue.valueOf(it) })
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "labelKey" -> b.labelKey = value.checkjstring()
                "labelArgs" -> b.labelArgs = toArgs(value)
                else -> super.set(key, value)
            }
        }
    }

    private fun uiProgressBar(b: ScriptUiProgressBar): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue =
            if (key.tojstring() == "value") num(b.value.toDouble()) else super.get(key)

        override fun set(key: LuaValue, value: LuaValue) =
            if (key.tojstring() == "value") b.value = value.checkdouble().toFloat() else super.set(key, value)
    }

    /** `value`, `step` and `enabled` read and write; `min` and `max` read, and `setRange(min, max)` changes them. */
    private fun uiSlider(s: ScriptUiSlider): LuaTable = object : LuaTable() {
        init {
            fn("setRange") { a -> bool(s.setRange(a.float(1), a.float(2))) }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "value" -> num(s.value.toDouble())
            "min" -> num(s.min.toDouble())
            "max" -> num(s.max.toDouble())
            "step" -> num(s.step.toDouble())
            "enabled" -> bool(s.enabled)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "value" -> s.value = value.checkdouble().toFloat()
                "step" -> s.step = value.checkdouble().toFloat()
                "enabled" -> s.enabled = value.checkboolean()
                else -> super.set(key, value)
            }
        }
    }

    /** `text` reads and writes what the player typed; `maxLength` and `keyboardOpen` read. */
    private fun uiTextInput(t: ScriptUiTextInput): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "text" -> LuaValue.valueOf(t.text)
            "maxLength" -> LuaValue.valueOf(t.maxLength)
            "keyboardOpen" -> bool(t.keyboardOpen)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            if (key.tojstring() == "text") t.text = value.checkjstring() else super.set(key, value)
        }
    }

    /**
     * `key`, `args` (a 1-based list of strings), the colors `color`, `outlineColor` and `shadowColor` ({x, y, z, w}),
     * `outlineWidth`, `shadowX`, `shadowY` and `visible` read and write the UI text.
     */
    private fun uiText(t: ScriptUiText): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "key" -> LuaValue.valueOf(t.key)
            "args" -> list(t.args.map { LuaValue.valueOf(it) })
            "color" -> colorProxy(t.color) { t.color = it }
            "outlineColor" -> colorProxy(t.outlineColor) { t.outlineColor = it }
            "outlineWidth" -> LuaValue.valueOf(t.outlineWidth.toDouble())
            "shadowColor" -> colorProxy(t.shadowColor) { t.shadowColor = it }
            "shadowX" -> LuaValue.valueOf(t.shadowX.toDouble())
            "shadowY" -> LuaValue.valueOf(t.shadowY.toDouble())
            "visible" -> bool(t.visible)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "key" -> t.key = value.checkjstring()
                "args" -> t.args = toArgs(value)
                "color" -> t.color = toColor(value)
                "outlineColor" -> t.outlineColor = toColor(value)
                "outlineWidth" -> t.outlineWidth = value.checkdouble().toFloat()
                "shadowColor" -> t.shadowColor = toColor(value)
                "shadowX" -> t.shadowX = value.checkdouble().toFloat()
                "shadowY" -> t.shadowY = value.checkdouble().toFloat()
                "visible" -> t.visible = value.checkboolean()
                else -> super.set(key, value)
            }
        }
    }

    /** `key`, `args` (a 1-based list of strings), `text` and `color` ({x, y, z, w}) read and write the label. */
    private fun worldText(t: ScriptWorldText): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "key" -> LuaValue.valueOf(t.key)
            "args" -> list(t.args.map { LuaValue.valueOf(it) })
            "text" -> LuaValue.valueOf(t.text)
            "color" -> colorProxy(t.color) { t.color = it }
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "key" -> t.key = value.checkjstring()
                "args" -> t.args = toArgs(value)
                "text" -> t.text = value.checkjstring()
                "color" -> t.color = toColor(value)
                else -> super.set(key, value)
            }
        }
    }

    /** `color` ({x, y, z, w}) and `emissive` ({x, y, z}) read and write the material; a field write stores it. */
    private fun material(m: ScriptMaterial): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "color" -> colorProxy(m.color) { m.color = it }
            "emissive" -> vectorProxy(m.emissive) { m.emissive = it }
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "color" -> m.color = toColor(value)
                "emissive" -> m.emissive = toVector(value)
                else -> super.set(key, value)
            }
        }
    }

    /** `model`, `material` (nil without a file) and `loading` read; `setMaterial(nil)` shows the model's own. */
    private fun renderer(r: ScriptRenderer): LuaTable = object : LuaTable() {
        init {
            fn("setModel") { a -> r.setModel(a.checkjstring(1)); LuaValue.NONE }
            fn("setMaterial") { a -> r.setMaterial(if (a.isnoneornil(1)) null else a.checkjstring(1)); LuaValue.NONE }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "model" -> r.model?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL
            "material" -> r.material?.let { LuaValue.valueOf(it) } ?: LuaValue.NIL
            "loading" -> bool(r.loading)
            else -> super.get(key)
        }
    }

    /** `visible` and `interactable` read and write the element, `focused` reads, `focus()` asks for the focus. */
    private fun uiElement(u: ScriptUiElement): LuaTable = object : LuaTable() {
        init {
            fn("focus") { u.focus(); LuaValue.NONE }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "visible" -> bool(u.visible)
            "interactable" -> bool(u.interactable)
            "focused" -> bool(u.focused)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "visible" -> u.visible = value.checkboolean()
                "interactable" -> u.interactable = value.checkboolean()
                else -> super.set(key, value)
            }
        }
    }

    private fun animator(an: ScriptAnimator): LuaTable = object : LuaTable() {
        init {
            fn("setFloat") { a -> bool(an.setFloat(a.checkjstring(1), a.checkdouble(2).toFloat())) }
            fn("getFloat") { a -> num(an.getFloat(a.checkjstring(1)).toDouble()) }
            fn("setBool") { a -> bool(an.setBool(a.checkjstring(1), a.checkboolean(2))) }
            fn("getBool") { a -> bool(an.getBool(a.checkjstring(1))) }
            fn("setTrigger") { a -> bool(an.setTrigger(a.checkjstring(1))) }
            fn("play") { a -> an.play(a.checkjstring(1)); LuaValue.NIL }
            fn("bonePosition") { a -> an.bonePosition(a.checkjstring(1))?.let { vectorProxy(it) } ?: LuaValue.NIL }
            fn("boneOrientation") { a -> an.boneOrientation(a.checkjstring(1))?.let(::quaternionTable) ?: LuaValue.NIL }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "hasController" -> bool(an.hasController)
            "state" -> LuaValue.valueOf(an.state)
            else -> super.get(key)
        }
    }

    /** Read only: writes to its fields are ignored. */
    private fun health(h: ScriptHealth): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "current" -> num(h.current.toDouble())
            "max" -> num(h.max.toDouble())
            "dead" -> bool(h.dead)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            if (key.tojstring() !in HEALTH_FIELDS) super.set(key, value)
        }
    }

    private val HEALTH_FIELDS = setOf("current", "max", "dead")

    private fun scatterItem(s: ScriptScatterItem): LuaTable = object : LuaTable() {
        init {
            fn("detach") { bool(s.detach()) }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "ruleId" -> LuaValue.valueOf(s.ruleId)
            "isRecording" -> bool(s.isRecording)
            else -> super.get(key)
        }
    }

    /** points is a 1-based list. */
    private fun navPath(p: ScriptNavPath): LuaTable = LuaTable().apply {
        set("points", list(p.points.map { vectorProxy(it) }))
        set("status", LuaValue.valueOf(p.status))
        set("complete", bool(p.complete))
        set("length", num(p.length.toDouble()))
    }

    private fun navAgent(n: ScriptNavAgent): LuaTable = object : LuaTable() {
        init {
            fn("setDestination") { a -> bool(n.setDestination(toVector(a.arg(1)), a.optboolean(2, false))) }
            fn("stop") { n.stop(); LuaValue.NIL }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "destination" -> n.destination?.let { vectorProxy(it) } ?: LuaValue.NIL
            "target" -> n.target?.let { entity(it) } ?: LuaValue.NIL
            "run" -> bool(n.run)
            "speed" -> num(n.speed.toDouble())
            "remainingDistance" -> num(n.remainingDistance.toDouble())
            "status" -> LuaValue.valueOf(n.status)
            "arrived" -> bool(n.arrived)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "destination" -> n.destination = if (value.isnil()) null else toVector(value)
                "target" -> n.target = (value as? EntityTable)?.entity
                "run" -> n.run = value.checkboolean()
                "speed" -> n.speed = value.checkdouble().toFloat()
                else -> super.set(key, value)
            }
        }
    }

    private fun ai(ai: ScriptAi): LuaTable = object : LuaTable() {
        init {
            fn("alert") { a -> bool((a.arg(1) as? EntityTable)?.let { ai.alert(it.entity) } ?: false) }
            fn("forceState") { a -> bool(ai.forceState(a.checkjstring(1))) }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "state" -> LuaValue.valueOf(ai.state)
            "stateTime" -> num(ai.stateTime.toDouble())
            "target" -> ai.target?.let { entity(it) } ?: LuaValue.NIL
            "seesTarget" -> bool(ai.seesTarget)
            "lastKnownPosition" -> vectorProxy(ai.lastKnownPosition)
            "faction" -> LuaValue.valueOf(ai.faction)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "faction" -> ai.faction = value.checkjstring()
                else -> super.set(key, value)
            }
        }
    }

    private fun vehicle(v: ScriptVehicle): LuaTable = object : LuaTable() {
        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "throttle" -> num(v.throttle.toDouble())
            "steering" -> num(v.steering.toDouble())
            "brake" -> num(v.brake.toDouble())
            "handBrake" -> num(v.handBrake.toDouble())
            "speed" -> num(v.speed.toDouble())
            "forward" -> vectorProxy(v.forward)
            "groundedWheels" -> LuaValue.valueOf(v.groundedWheels)
            "rpm" -> num(v.rpm.toDouble())
            "gear" -> LuaValue.valueOf(v.gear)
            "wheels" -> list(v.wheels.map { wheel(it) })
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "throttle" -> v.throttle = value.checkdouble().toFloat()
                "steering" -> v.steering = value.checkdouble().toFloat()
                "brake" -> v.brake = value.checkdouble().toFloat()
                "handBrake" -> v.handBrake = value.checkdouble().toFloat()
                else -> super.set(key, value)
            }
        }
    }

    /** An element of `vehicle.wheels`, indexed from 1. */
    private fun wheel(w: ScriptWheel): LuaTable = LuaTable().apply {
        set("grounded", bool(w.grounded))
        set("compression", num(w.compression.toDouble()))
        set("steerAngle", num(w.steerAngle.toDouble()))
        set("angularVelocity", num(w.angularVelocity.toDouble()))
        set("rotationAngle", num(w.rotationAngle.toDouble()))
        set("load", num(w.load.toDouble()))
        set("longitudinalSlip", num(w.longitudinalSlip.toDouble()))
        set("lateralSlip", num(w.lateralSlip.toDouble()))
        w.contactPoint?.let { set("contactPoint", vectorProxy(it)) }
        w.contactSurface?.let { set("contactSurface", LuaValue.valueOf(it)) }
    }

    private fun rigidBody(b: ScriptRigidBody): LuaTable = object : LuaTable() {
        init {
            fn("teleport") { a -> bool(b.teleport(toVector(a.arg(1)), if (a.isnil(2)) null else toVector(a.arg(2)))) }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "mass" -> num(b.mass.toDouble())
            "linearVelocity" -> vectorProxy(b.linearVelocity) { b.linearVelocity = it }
            "angularVelocity" -> vectorProxy(b.angularVelocity) { b.angularVelocity = it }
            "gravityScale" -> num(b.gravityScale.toDouble())
            "useCCD" -> LuaBoolean.valueOf(b.useCCD)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "mass" -> b.mass = value.checkdouble().toFloat()
                "linearVelocity" -> b.linearVelocity = toVector(value)
                "angularVelocity" -> b.angularVelocity = toVector(value)
                "gravityScale" -> b.gravityScale = value.checkdouble().toFloat()
                "useCCD" -> b.useCCD = value.checkboolean()
                else -> super.set(key, value)
            }
        }
    }

    /** `ctx.game`: the player settings and `paused` read and write; `language` and `frameRates` are read-only. */
    private fun gameTable(g: ScriptGame): LuaTable = object : LuaTable() {
        init {
            fn("setLanguage") { a -> bool(g.setLanguage(a.checkjstring(1))) }
            fn("quit") { bool(g.quit()) }
        }

        override fun get(key: LuaValue): LuaValue = when (key.tojstring()) {
            "masterVolume" -> num(g.masterVolume.toDouble())
            "musicVolume" -> num(g.musicVolume.toDouble())
            "effectsVolume" -> num(g.effectsVolume.toDouble())
            "uiVolume" -> num(g.uiVolume.toDouble())
            "frameRate" -> LuaValue.valueOf(g.frameRate)
            "frameRates" -> list(g.frameRates.map { LuaValue.valueOf(it) })
            "fullscreen" -> bool(g.fullscreen)
            "language" -> LuaValue.valueOf(g.language)
            "paused" -> bool(g.paused)
            else -> super.get(key)
        }

        override fun set(key: LuaValue, value: LuaValue) {
            when (key.tojstring()) {
                "masterVolume" -> g.masterVolume = value.checkdouble().toFloat()
                "musicVolume" -> g.musicVolume = value.checkdouble().toFloat()
                "effectsVolume" -> g.effectsVolume = value.checkdouble().toFloat()
                "uiVolume" -> g.uiVolume = value.checkdouble().toFloat()
                "frameRate" -> g.frameRate = value.checkjstring()
                "fullscreen" -> g.fullscreen = value.checkboolean()
                "paused" -> g.paused = value.checkboolean()
                else -> super.set(key, value)
            }
        }
    }

    private fun isVector(v: LuaValue) = listOf("x", "y", "z").all { v.get(it).isnumber() }

    /** `entity.setParent(parent | nil, keepWorldPosition = true)`; false for anything but an entity or nil. */
    private fun setParent(e: ScriptEntity, a: Varargs): Boolean {
        val target = a.arg(1)
        val keep = a.optboolean(2, true)
        return when {
            target.isnil() -> e.setParent(null, keep)
            target is EntityTable -> e.setParent(target.entity, keep)
            else -> false
        }
    }

    private fun optVector(v: LuaValue): Vector3f? = if (v.isnil()) null else toVector(v)

    /** The strings of a 1-based list; a number in it becomes its text. */
    private fun toArgs(v: LuaValue): List<String> = (1..v.checktable().length()).map { v.get(it).tojstring() }

    private fun list(items: List<LuaValue>): LuaTable = LuaTable().apply { items.forEachIndexed { i, v -> set(i + 1, v) } }

    private fun bool(b: Boolean): LuaValue = LuaBoolean.valueOf(b)
    private fun num(d: Double): LuaValue = LuaDouble.valueOf(d)

    private fun LuaTable.fn(name: String, body: (Varargs) -> LuaValue) {
        set(name, object : VarArgFunction() {
            override fun invoke(args: Varargs): Varargs = body(args)
        })
    }

    private fun toLua(v: Any?): LuaValue = when (v) {
        null -> LuaValue.NIL
        is Boolean -> bool(v)
        is Int -> LuaValue.valueOf(v)
        is Number -> num(v.toDouble())
        is ScriptAiStateChange -> LuaTable().apply {
            set("entity", entity(v.entity))
            set("from", LuaValue.valueOf(v.from))
            set("to", LuaValue.valueOf(v.to))
        }
        is ScriptAiTargetSpotted -> LuaTable().apply {
            set("entity", entity(v.entity))
            set("target", entity(v.target))
        }
        is ScriptAnimationEvent -> LuaTable().apply {
            set("entity", entity(v.entity))
            set("name", LuaValue.valueOf(v.name))
            set("state", LuaValue.valueOf(v.state))
        }
        is ScriptUiClick -> LuaTable().apply { set("entity", entity(v.entity)) }
        is ScriptUiTextSubmit -> LuaTable().apply {
            set("entity", entity(v.entity))
            set("text", LuaValue.valueOf(v.text))
        }
        is ScriptUiSliderChange -> LuaTable().apply {
            set("entity", entity(v.entity))
            set("value", num(v.value.toDouble()))
        }
        is ScriptUiFocusChange -> LuaTable().apply {
            set("from", v.from?.let { entity(it) } ?: LuaValue.NIL)
            set("to", v.to?.let { entity(it) } ?: LuaValue.NIL)
        }
        is ScriptCollision -> LuaTable().apply {
            set("self", entity(v.self))
            set("other", entity(v.other))
            set("point", vectorProxy(v.point))
            set("normal", vectorProxy(v.normal))
            set("impulse", num(v.impulse.toDouble()))
        }
        is ScriptContact -> LuaTable().apply {
            set("self", entity(v.self))
            set("other", entity(v.other))
        }
        is ScriptBreak -> breakTable(v)
        is ScriptStatChange -> LuaTable().apply {
            set("owner", LuaValue.valueOf(v.owner))
            set("stat", LuaValue.valueOf(v.stat))
            set("old", num(v.old.toDouble()))
            set("new", num(v.new.toDouble()))
        }
        is ScriptEntity -> entity(v)
        is Vector3f -> vectorProxy(Vector3f(v))
        is Map<*, *> -> LuaTable().apply { v.forEach { (key, value) -> set(key.toString(), toLua(value)) } }
        is List<*> -> list(v.map { toLua(it) })
        else -> LuaValue.valueOf(v.toString())
    }

    private fun breakTable(v: ScriptBreak) = LuaTable().apply {
        set("target", entity(v.target))
        set("attacker", v.attacker?.let { entity(it) } ?: LuaValue.NIL)
        set("point", vectorProxy(v.point))
        set("impulse", num(v.impulse.toDouble()))
        set("surface", LuaValue.valueOf(v.surface))
    }

    private fun fromLua(v: LuaValue): Any? = when {
        v.isnil() -> null
        v.isboolean() -> v.toboolean()
        v.isint() -> v.toint()
        v.isnumber() -> v.todouble()
        else -> v.tojstring()
    }
}
