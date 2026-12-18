package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScatterPrefabResolver
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.SceneScriptSpawner
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptHierarchy
import com.pafoid.skate.engine.scripting.runtime.ScriptPrimitives
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptSceneImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.scripting.runtime.ScriptSpawner
import org.joml.Vector3f
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Scripts spawn prefabs and primitives, disable and re-enable entities and reparent them. */
class ScriptSpawnTest {

    /** Knows one project prefab; counts what it resolved. */
    private class FakeSpawner : ScriptSpawner {
        val resolved = mutableListOf<String>()
        override fun prefab(reference: String): GameObject? =
            if (reference == SNOWBALL) GameObject("Snowball").addComponent(Transform(Vector3f(0f, 5f, 0f))) else null
        override fun resolve(go: GameObject) { resolved += go.name }
    }

    private class World {
        val scene = Scene()
        val hand = GameObject("Hand").addComponent(Transform(Vector3f(10f, 0f, 0f))).also { scene.addChild(it) }
        val thrower = GameObject("Thrower").addComponent(Transform()).also { scene.addChild(it) }
        val warnings = mutableListOf<String>()
        val spawner = FakeSpawner()
        val api = ScriptSceneImpl({ scene }, spawner = spawner, warn = { warnings += it })

        fun snowball(): GameObject? =
            (scene.children + hand.children).firstOrNull { it.name == "Snowball" }
    }

    private fun near(expected: Vector3f, actual: Vector3f) =
        assertTrue(expected.distance(actual) < 1e-4f, "expected $expected, was $actual")

    @Test
    fun Spawn_AddsThePrefabAtTheWorldPosition_UnderTheParent() {
        val w = World()

        val top = assertNotNull(w.api.spawn(SNOWBALL))
        val held = assertNotNull(w.api.spawn(SNOWBALL, Vector3f(11f, 2f, 3f), ScriptEntityImpl(w.hand)))

        val topGo = (top as ScriptEntityImpl).gameObject
        assertSame(w.scene, topGo.parent)
        near(Vector3f(0f, 5f, 0f), topGo.getComponent<Transform>()!!.translation) // its own position
        val heldGo = (held as ScriptEntityImpl).gameObject
        assertSame(w.hand, heldGo.parent)
        near(Vector3f(1f, 2f, 3f), heldGo.getComponent<Transform>()!!.translation) // local to the hand at x = 10
        assertEquals("Hand", held.parent?.name)
        assertNull(top.parent)
        assertEquals(emptyList(), w.warnings)
    }

    @Test
    fun Spawn_UnknownPrefab_BadPosition_OrParentOutsideTheScene_IsNullAndWarned() {
        val w = World()

        assertNull(w.api.spawn("Prefabs/Missing.prefab"))
        assertNull(w.api.spawn(SNOWBALL, Vector3f(Float.NaN, 0f, 0f)))
        assertNull(w.api.spawn(SNOWBALL, null, ScriptEntityImpl(GameObject("Elsewhere"))))
        assertNull(w.api.spawnPrimitive("torus"))
        assertNull(w.api.spawnPrimitive("cube", body = "floating"))

        assertEquals(5, w.warnings.size, w.warnings.toString())
        assertTrue("Missing.prefab" in w.warnings[0])
        assertNull(w.snowball(), "nothing was added")
    }

    @Test
    fun Spawn_ThrowingSpawner_IsWarnedNotThrown() {
        val warnings = mutableListOf<String>()
        val api = ScriptSceneImpl({ Scene() }, spawner = object : ScriptSpawner {
            override fun prefab(reference: String): GameObject? = error("broken file")
        }, warn = { warnings += it })

        assertNull(api.spawn("x.prefab"))
        assertTrue(warnings.single().endsWith("broken file"), warnings.toString())
    }

    @Test
    fun SpawnPrimitive_EveryShapeHasAMeshAColliderAndTheAskedBody() {
        val w = World()

        ScriptPrimitives.shapes.forEach { shape ->
            val go = (assertNotNull(w.api.spawnPrimitive(shape, Vector3f(0f, 1f, 0f))) as ScriptEntityImpl).gameObject
            assertNotNull(go.getComponent<RenderComponent>()?.model?.path, shape)
            assertTrue(go.components.any { it.javaClass.simpleName.endsWith("Collider3D") }, shape)
            assertEquals(BodyType.Static, go.getComponent<RigidBody3D>()?.bodyType, shape)
            near(Vector3f(0f, 1f, 0f), go.getComponent<Transform>()!!.translation)
        }
        val ball = (assertNotNull(w.api.spawnPrimitive("SPHERE", body = "dynamic")) as ScriptEntityImpl).gameObject
        assertEquals(BodyType.Dynamic, ball.getComponent<RigidBody3D>()?.bodyType)
        val ghost = (assertNotNull(w.api.spawnPrimitive("cube", body = "none")) as ScriptEntityImpl).gameObject
        assertNull(ghost.getComponent<RigidBody3D>())
        near(Vector3f(0.5f), ghost.getComponent<Transform>()!!.scale) // the engine cube spans ±1: 1 m across
        assertEquals(listOf("Cube", "Sphere", "Cylinder", "Plane", "Sphere", "Cube"), w.spawner.resolved)
    }

    @Test
    fun Active_And_Visible_WriteTheEntityFlags() {
        val w = World()
        val e = ScriptEntityImpl(w.hand)

        e.active = false
        e.visible = false
        assertFalse(w.hand.isEnabled)
        assertFalse(w.hand.isVisible)
        assertFalse(e.active)
        e.active = true
        e.visible = true
        assertTrue(w.hand.isEnabled && w.hand.isVisible)
    }

    @Test
    fun SetParent_KeepsTheWorldPose_OrTheLocalOneWhenAsked() {
        val w = World()
        w.hand.getComponent<Transform>()!!.apply { rotation.set(0f, 90f, 0f); scale.set(2f) }
        val ball = GameObject("Ball").addComponent(Transform(Vector3f(10f, 0f, -4f))).also { w.scene.addChild(it) }
        val e = ScriptEntityImpl(ball)

        assertTrue(e.setParent(ScriptEntityImpl(w.hand)))
        assertSame(w.hand, ball.parent)
        val world = Vector3f()
        ScriptHierarchy.world(ball).getTranslation(world)
        near(Vector3f(10f, 0f, -4f), world)
        near(Vector3f(0.5f), ball.getComponent<Transform>()!!.scale)

        assertTrue(e.setParent(null))
        assertSame(w.scene, ball.parent)
        near(Vector3f(10f, 0f, -4f), ball.getComponent<Transform>()!!.translation)
        near(Vector3f(1f), ball.getComponent<Transform>()!!.scale)

        assertTrue(e.setParent(ScriptEntityImpl(w.hand), keepWorldPosition = false))
        near(Vector3f(10f, 0f, -4f), ball.getComponent<Transform>()!!.translation) // now local to the hand
    }

    @Test
    fun SetParent_RefusesCyclesAndEntitiesOutsideTheScene() {
        val w = World()
        val finger = GameObject("Finger").addComponent(Transform()).also { w.hand.addChild(it) }
        val hand = ScriptEntityImpl(w.hand)

        assertFalse(hand.setParent(hand))
        assertFalse(hand.setParent(ScriptEntityImpl(finger)))
        assertFalse(hand.setParent(ScriptEntityImpl(GameObject("Elsewhere"))))
        assertFalse(ScriptEntityImpl(GameObject("Loose")).setParent(hand))
        assertSame(w.scene, w.hand.parent)
        assertSame(w.hand, finger.parent)
    }

    @Test
    fun SceneScriptSpawner_EngineIdsGoToTheEngine_PathsToTheProjectPrefabs() {
        val asked = mutableListOf<String>()
        val resolved = mutableListOf<String>()
        val spawner = SceneScriptSpawner(
            prefabs = ScatterPrefabResolver { ref ->
                asked += ref
                GameObject("FromFile").takeIf { ref.endsWith(".prefab") }
            },
            enginePrefab = { type -> GameObject(type.name) },
            resolveAssets = { resolved += it.name },
        )

        assertEquals("CRATE", spawner.prefab("crate")?.name)
        assertEquals("POINT_LIGHT", spawner.prefab("Point_Light")?.name)
        assertEquals("FromFile", spawner.prefab("Prefabs/Snowball.prefab")?.name)
        assertNull(spawner.prefab("nothing"))
        assertEquals(listOf("Prefabs/Snowball.prefab", "nothing"), asked)
        assertEquals(listOf("FromFile"), resolved, "engine prefabs load their own assets")
        assertTrue(PrefabType.entries.isNotEmpty())
    }

    // The same scenario in each language: spawn, disable, re-enable, reparent under the hand (at x = 10).

    private fun play(host: ScriptHost, path: String, source: String): World {
        val w = World()
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        val rt = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            services = ScriptServices(spawner = w.spawner),
            sceneRoot = { w.scene },
            onError = { errors += it },
            logSink = { _, m -> logs += m.substringAfter("] ") },
            readSource = { source },
        )
        rt.update(listOf(ScriptComponent(path).also { w.thrower.addComponent(it) }), 0.1f)

        assertEquals(emptyList(), errors)
        assertEquals(listOf("spawned Snowball true", "disabled false", "under Hand true"), logs)
        val ball = assertNotNull(w.snowball())
        assertSame(w.hand, ball.parent)
        assertTrue(ball.isEnabled)
        near(Vector3f(-9f, 2f, 3f), ball.getComponent<Transform>()!!.translation) // world (1, 2, 3) kept
        return w
    }

    @Test
    fun KotlinScript_SpawnsDisablesEnablesAndReparents() {
        play(
            KotlinScriptHost(), "Thrower.kts",
            """
            onCreate { ctx ->
                val ball = ctx.scene.spawn("$SNOWBALL", Vector3f(1f, 2f, 3f))!!
                ctx.log.info("spawned ${'$'}{ball.name} ${'$'}{ball.active}")
                ball.active = false
                ctx.log.info("disabled ${'$'}{ball.active}")
                ball.active = true
                val moved = ball.setParent(ctx.scene.find("Hand"))
                ctx.log.info("under ${'$'}{ball.parent?.name} ${'$'}moved")
            }
            """.trimIndent(),
        )
    }

    @Test
    fun LuaScript_SpawnsDisablesEnablesAndReparents() {
        play(
            LuaScriptHost(), "thrower.lua",
            """
            function onCreate(ctx)
              local ball = ctx.scene.spawn("$SNOWBALL", {x = 1, y = 2, z = 3})
              ctx.log.info("spawned " .. ball.name .. " " .. tostring(ball.active))
              ball.active = false
              ctx.log.info("disabled " .. tostring(ball.active))
              ball.active = true
              local moved = ball.setParent(ctx.scene.find("Hand"))
              ctx.log.info("under " .. ball.parent.name .. " " .. tostring(moved))
            end
            """.trimIndent(),
        )
    }

    @Test
    fun ScriptingSystem_GivesItsScriptsTheServicesSpawner() {
        val w = World()
        val path = "spawner.lua"
        val source = "function onCreate(ctx) ctx.scene.spawn('$SNOWBALL', nil, ctx.scene.find('Hand')) end"
        val scripting = ScriptingSystem(
            LoggerService(), EventSystem(), ScriptServices(spawner = w.spawner),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(LuaScriptHost()) },
        )
        w.thrower.addComponent(ScriptComponent(path))
        scripting.init(w.scene)
        w.scene.isRunning = true

        scripting.update(1f / 60f)

        assertSame(w.hand, w.snowball()?.parent)
    }

    private companion object {
        const val SNOWBALL = "Prefabs/Snowball.prefab"
    }
}
