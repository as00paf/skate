package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.attachComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptDataComponent
import com.pafoid.skate.engine.ecs.components.ScriptDataTypes
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.TrickCompleted
import com.pafoid.skate.engine.events.TriggerEntered
import com.pafoid.skate.engine.gameplay.ActionPresets
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.modules.HookLedger
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ProjectScripts
import com.pafoid.skate.engine.scripting.runtime.ReplicatedFields
import com.pafoid.skate.engine.ui.GameOptions
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Project scripts register hooks in each language, and reloading releases them. */
class ProjectScriptsTest {

    private val events = EventSystem()
    private val systems = SystemManager()
    private val options = GameOptions()
    private val targets = HookLedger.EngineTargets(systems, events, options)
    private val ledger = HookLedger()
    private val errors = mutableListOf<ScriptError>()
    private val logs = mutableListOf<String>()
    private val sources = mutableMapOf<String, String>()
    private val hosts = ScriptHostRegistry().apply {
        register(LuaScriptHost())
        register(tsHost)
        register(ktHost)
    }
    private val scripts = ProjectScripts(hosts, ledger, onError = { errors += it }, logSink = { _, m -> logs += m }, readSource = { sources[it] })

    @AfterEach
    fun cleanUp() {
        scripts.uninstall()
        scripts.unloadAll()
        ledger.owners.forEach { ledger.release(it) }
    }

    private fun lua(prefix: String) = """
        function register(hooks)
          hooks.component("${prefix}Coin", { value = 1, spin = true, dir = { x = 0, y = 1, z = 0 } }, { "value" })
          hooks.system("$prefix.spin", { "${prefix}Coin" }, function(ctx, dt)
            for _, e in ipairs(ctx.entities) do
              local d = e.data("${prefix}Coin")
              d.value = d.value + 1
              d.dir.x = 5
            end
          end)
          hooks.actionPreset("$prefix.preset", { { id = "$prefix.jump", keys = { 32 } } })
          hooks.option("$prefix.mode", { "a", "b" }, "a", "options.mode", function(v) chosen = v end)
          hooks.on("trick.completed", function(p) hooks_seen = p.trickName end)
        end
    """.trimIndent()

    private fun ts(prefix: String) = """
        export function register(hooks: any): void {
            hooks.component("${prefix}Coin", { value: 1, spin: true, dir: { x: 0, y: 1, z: 0 } }, ["value"]);
            hooks.system("$prefix.spin", ["${prefix}Coin"], (ctx: any, dt: number) => {
                for (const e of ctx.entities) {
                    const d = e.data("${prefix}Coin");
                    d.value = d.value + 1;
                    d.dir.x = 5;
                }
            });
            hooks.actionPreset("$prefix.preset", [{ id: "$prefix.jump", keys: [32] }]);
            hooks.option("$prefix.mode", ["a", "b"], "a", "options.mode", (v: string) => {});
            hooks.on("trick.completed", (p: any) => {});
        }
    """.trimIndent()

    private fun kts(prefix: String) = """
        onRegister { hooks ->
            hooks.component("${prefix}Coin", mapOf("value" to 1, "spin" to true, "dir" to Vector3f(0f, 1f, 0f)), replicated = listOf("value"))
            hooks.system("$prefix.spin", listOf("${prefix}Coin")) { ctx, _ ->
                ctx.entities.forEach { e ->
                    val d = e.data("${prefix}Coin")!!
                    d["value"] = (d["value"] as Double) + 1
                    (d["dir"] as Vector3f).x = 5f
                }
            }
            hooks.actionPreset("$prefix.preset", listOf(hooks.action("$prefix.jump", keys = listOf(32))))
            hooks.option("$prefix.mode", listOf("a", "b"), "a", "options.mode") { }
            hooks.on("trick.completed") { }
        }
    """.trimIndent()

    private fun coinScene(prefix: String): Pair<Scene, ScriptDataComponent> {
        val coin = ScriptDataComponent.create("${prefix}Coin").orFail()
        val scene = Scene("S").apply {
            addChild(GameObject("coin").apply { addComponent(Transform()); addComponent(coin) })
            addChild(GameObject("plain").apply { addComponent(Transform()) })
        }
        return scene to coin
    }

    /** Registers, runs the system in Play, then reloads the script as an empty file: everything is released. */
    private fun exercise(path: String, text: String, prefix: String) {
        sources[path] = text
        scripts.load(listOf(path))
        assertEquals(emptyList(), errors, logs.joinToString("\n"))

        assertTrue(ScriptDataTypes.isRegistered("${prefix}Coin"))
        assertEquals(listOf("value"), ReplicatedFields["${prefix}Coin"], "SCR-47: replicated fields")
        assertEquals(listOf(ActionBinding.Key(32)), ActionPresets.applyTo(ActionMap()).definition("$prefix.jump")?.defaults)
        assertFalse("$prefix.mode" in options, "options wait for Play")

        scripts.install(targets)
        assertTrue("$prefix.mode" in options)
        val (scene, coin) = coinScene(prefix)
        scene.isRunning = true
        systems.loadScene(scene)
        systems.update(1f / 60f)
        assertEquals(2.0, coin.values["value"], logs.joinToString("\n"))
        assertEquals(5f, (coin.values["dir"] as Vector3f).x)
        assertEquals(emptyList(), errors, logs.joinToString("\n"))
        assertTrue(scripts.status().single().registrations.containsAll(listOf("component:script:${prefix}Coin", "system:script:$prefix.spin")))

        sources[path] = if (path.endsWith(".lua")) "-- nothing\n" else "// nothing\n"
        assertEquals(listOf(path), scripts.refresh())
        assertFalse(ScriptDataTypes.isRegistered("${prefix}Coin"))
        assertEquals(emptyList(), ReplicatedFields["${prefix}Coin"])
        assertFalse("$prefix.preset" in ActionPresets.ids)
        assertFalse("$prefix.mode" in options)
        assertTrue(systems.systems.none { it.displayName.startsWith("Script:") })
        assertEquals(emptyList(), ledger.owners.toList())
        systems.update(1f / 60f)
        assertEquals(2.0, coin.values["value"], "the released system no longer runs; the component keeps its values")
    }

    @Test
    fun LuaProjectScript_RegistersAndReleasesOnReload() = exercise("Code/game.lua", lua("lua"), "lua")

    @Test
    fun TypeScriptProjectScript_RegistersAndReleasesOnReload() = exercise("Code/game.ts", ts("ts"), "ts")

    @Test
    fun KotlinProjectScript_RegistersAndReleasesOnReload() = exercise("Code/game.kts", kts("kt"), "kt")

    @Test
    fun ScriptLoadedDuringPlay_InstallsAtOnce_AndEngineEventsReachHandlers() {
        scripts.install(targets)
        sources["Code/a.lua"] = """
            function register(hooks)
              hooks.on("trick.completed", function(p) error("got " .. p.trickName) end)
              hooks.option("live.mode", { "a", "b" }, "b", "options.mode", function(v) end)
            end
        """.trimIndent()
        scripts.load(listOf("Code/a.lua"))
        assertTrue("live.mode" in options)
        assertEquals(emptyList(), errors)
        events.publish(TrickCompleted("kickflip", 100, 1f))
        assertTrue("got kickflip" in errors.single().message, errors.toString())
        assertFalse("live.mode" in options, "a failing handler releases its script")
    }

    @Test
    fun ProjectScripts_HearCollisions_InLuaAndTypeScript() {
        scripts.install(targets)
        sources["Code/hits.lua"] = """
            function register(hooks)
              hooks.on("physics.collision", function(c) error("lua " .. c.self.name .. " hit " .. c.other.name .. " " .. c.impulse) end)
            end
        """.trimIndent()
        sources["Code/gates.ts"] = """
            export function register(hooks: any): void {
                hooks.on("physics.trigger_entered", (c: any) => { throw new Error("ts " + c.other.name + " in " + c.self.name); });
            }
        """.trimIndent()
        scripts.load(listOf("Code/hits.lua", "Code/gates.ts"))
        assertEquals(emptyList(), errors)
        val snowball = GameObject("Snowball")
        events.publish(Collision(snowball, GameObject("Wall"), Vector3f(), Vector3f(), 2.5f))
        events.publish(TriggerEntered(GameObject("Gate"), snowball))

        val messages = errors.map { it.message }
        assertTrue(messages.any { "lua Snowball hit Wall 2.5" in it }, messages.toString())
        assertTrue(messages.any { "ts Snowball in Gate" in it }, messages.toString())
    }

    @Test
    fun SecondScriptRegisteringTheSameComponent_IsRefusedWithBothOwners() {
        sources["Code/a.lua"] = """function register(hooks) hooks.component("Dup", { n = 1 }) end"""
        sources["Code/b.lua"] = """function register(hooks) ok = hooks.component("Dup", { n = 2 }) end"""
        scripts.load(listOf("Code/b.lua", "Code/a.lua"))

        assertEquals(1.0, ScriptDataTypes["Dup"].orFail().defaults["n"], "path order: a.lua registers first")
        assertTrue(logs.any { "Code/b.lua" in it && "Code/a.lua" in it }, logs.joinToString("\n"))
        scripts.unload("Code/a.lua")
        assertFalse(ScriptDataTypes.isRegistered("Dup"))
    }

    @Test
    fun RegisterThatThrows_DisablesOnlyThatScript_AndRollsBack() {
        sources["Code/bad.lua"] = "function register(hooks)\n  hooks.component(\"Half\", { n = 1 })\n  error(\"boom\")\nend"
        sources["Code/good.lua"] = """function register(hooks) hooks.component("Fine", { n = 1 }) end"""
        scripts.load(listOf("Code/bad.lua", "Code/good.lua"))

        assertFalse(ScriptDataTypes.isRegistered("Half"))
        assertTrue(ScriptDataTypes.isRegistered("Fine"))
        val bad = scripts.status().single { it.path == "Code/bad.lua" }
        assertEquals(ProjectScripts.State.FAILED, bad.state)
        assertEquals(3, errors.single().line)
    }

    /** A system's ctx.scene.destroy returns true and the entity (with its children) is gone after the step. */
    private fun destroys(path: String, text: String, type: String) {
        sources[path] = text
        scripts.load(listOf(path))
        scripts.install(targets)
        val gem = GameObject("gem").apply {
            addComponent(Transform())
            addComponent(ScriptDataComponent.create(type).orFail())
        }
        gem.addChild(GameObject("sparkle").apply { addComponent(Transform()) })
        val scene = Scene("S").apply {
            addChild(gem)
            addChild(GameObject("rock").apply { addComponent(Transform()) })
        }
        scene.isRunning = true
        systems.loadScene(scene)
        systems.update(1f / 60f)

        assertEquals(emptyList(), errors, logs.joinToString("\n"))
        assertTrue(logs.any { it.endsWith("destroyed true") }, logs.joinToString("\n"))
        assertEquals(listOf("rock"), scene.getAllChildren().map { it.name })
        assertNull(gem.parent)
        val before = logs.size
        systems.update(1f / 60f)
        assertEquals(before, logs.size, "nothing left to collect")
    }

    @Test
    fun LuaProjectSystem_DestroysEntities() = destroys(
        "Code/collect.lua",
        """
        function register(hooks)
          hooks.component("LuaGem", { n = 1 })
          hooks.system("lua.collect", { "LuaGem" }, function(ctx, dt)
            for _, e in ipairs(ctx.entities) do
              ctx.log.info("destroyed " .. tostring(ctx.scene.destroy(e)))
            end
          end)
        end
        """.trimIndent(),
        "LuaGem",
    )

    @Test
    fun TypeScriptProjectSystem_DestroysEntities() = destroys(
        "Code/collect.ts",
        """
        export function register(hooks: any): void {
            hooks.component("TsGem", { n: 1 });
            hooks.system("ts.collect", ["TsGem"], (ctx: any, dt: number) => {
                for (const e of ctx.entities) ctx.log.info("destroyed " + ctx.scene.destroy(e));
            });
        }
        """.trimIndent(),
        "TsGem",
    )

    @Test
    fun SystemThatThrows_DisablesItsScript_AndReportsTheLine() {
        sources["Code/s.lua"] = "function register(hooks)\n  hooks.component(\"Boom\", { n = 1 })\n  hooks.system(\"boom\", { \"Boom\" }, function(ctx, dt)\n    error(\"bad\")\n  end)\nend"
        scripts.load(listOf("Code/s.lua"))
        scripts.install(targets)
        val (scene, _) = ScriptDataComponent.create("Boom").orFail().let { c ->
            Scene("S").apply { addChild(GameObject("b").apply { addComponent(c) }) } to c
        }
        scene.isRunning = true
        systems.loadScene(scene)
        systems.update(1f / 60f)

        assertEquals(4, errors.single().line)
        assertEquals(ProjectScripts.State.FAILED, scripts.status().single().state)
        assertFalse(ScriptDataTypes.isRegistered("Boom"))
    }

    @Test
    fun ScriptDataComponent_SavesAsOneMap_AndLoadsBackWithoutItsType() {
        ScriptDataTypes.register("Saved", mapOf("value" to 3, "label" to "gold", "dir" to Vector3f(1f, 2f, 3f)))
        val serializer = Serializer()
        val scene = Scene("S").apply {
            addChild(GameObject("coin").apply {
                attachComponent(Transform())
                attachComponent(checkNotNull(ScriptDataComponent.create("Saved")))
            })
        }
        val text = serializer.encodeFile(FileKind.SCENE, scene)
        assertTrue("\"typeId\": \"script:Saved\"" in text, text)
        assertTrue("\"values\": {" in text, text)

        ScriptDataTypes.unregister("Saved")
        val loaded = serializer.decodeFile<Scene>(FileKind.SCENE, text)
        val data = loaded.children.single().components.filterIsInstance<ScriptDataComponent>().single()
        assertEquals("script:Saved", data.typeId)
        assertEquals(3.0, data.values["value"])
        assertEquals("gold", data.values["label"])
        assertEquals(Vector3f(1f, 2f, 3f), data.values["dir"])
        assertEquals(text, serializer.encodeFile(FileKind.SCENE, loaded))
    }

    @Test
    fun ScriptData_KeepsFieldTypes() {
        ScriptDataTypes.register("Typed", mapOf("n" to 1, "on" to false))
        try {
            val c = ScriptDataComponent.create("Typed").orFail()
            c.values["n"] = 4
            assertEquals(4.0, c.values["n"])
            assertFailsWith<IllegalArgumentException> { c.values["n"] = "four" }
            assertFailsWith<IllegalArgumentException> { c.values["missing"] = 1 }
            assertFailsWith<IllegalArgumentException> { ScriptDataTypes.register("Bad", mapOf("x" to listOf(1))) }
            assertFalse(ScriptDataTypes.register("Typed", mapOf("n" to 2)))
            assertNull(ScriptDataComponent.create("Unknown"))
            assertNotNull(GameObject("g").apply { addComponent(c) })
        } finally {
            ScriptDataTypes.unregister("Typed")
        }
    }

    @Test
    fun Discover_ListsScriptsButNotModuleSources() {
        val dir = kotlin.io.path.createTempDirectory("code").toFile()
        try {
            listOf("Game.kt", "b.lua", "a/x.ts", "z.kts", "notes.md").forEach { dir.resolve(it).apply { parentFile.mkdirs(); writeText("") } }
            val found = ProjectScripts.discover(dir).map { it.removePrefix(dir.path).replace('\\', '/') }
            assertEquals(listOf("/a/x.ts", "/b.lua", "/z.kts"), found)
        } finally {
            dir.deleteRecursively()
        }
    }

    private companion object {
        val tsHost: ScriptHost = TypeScriptHost()
        val ktHost: ScriptHost = KotlinScriptHost()
    }
}
