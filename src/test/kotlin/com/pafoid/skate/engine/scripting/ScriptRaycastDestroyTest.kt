package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.SceneScriptPhysics
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** SCR-14: a script raycast names the entity it hit, and scripts can destroy entities. */
class ScriptRaycastDestroyTest {

    private class RayQueries(var hit: PhysicsHit?) : ScenePhysicsQueries {
        var queried = false
        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? {
            queried = true
            return hit
        }
        override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) = listOfNotNull(hit)
        override fun shapeCast(shape: ColliderShape, from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?): PhysicsHit? = null
        override fun overlap(shape: ColliderShape, position: Vector3f, rotation: Quaternionf, layerMask: Int, excludeBody: IPhysicsBody3D?) = emptyList<GameObject>()
    }

    /** Hands out the Kotlin [Script]s it was built with, by path. */
    private class FakeHost(val scripts: Map<String, () -> Script>) : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = scripts.getValue(source.path)()
        })
    }

    private fun hitOn(go: GameObject?) = PhysicsHit(go, Vector3f(0f, 0f, 4f), Vector3f(0f, 0f, -1f), 0.4f)

    private fun entity(name: String) = GameObject(name).addComponent(Transform())

    private fun scripted(go: GameObject, path: String) = ScriptComponent(path).also { go.addComponent(it) }

    @Test
    fun RaycastHit_ReturnsTheHitEntityPointNormalAndDistance() {
        val crate = entity("Crate")
        val physics = SceneScriptPhysics(RayQueries(hitOn(crate))) { Vector3f() }

        val hit = assertNotNull(physics.raycastHit(Vector3f(), Vector3f(0f, 0f, 10f)))

        assertEquals("Crate", hit.entity?.name)
        assertSame(crate, (hit.entity as ScriptEntityImpl).gameObject)
        assertEquals(Vector3f(0f, 0f, 4f), hit.point)
        assertEquals(Vector3f(0f, 0f, -1f), hit.normal)
        assertEquals(4f, hit.distance, 1e-5f)
        hit.point.x = 99f
        assertEquals(0f, hit.point.x, "point is a copy")
    }

    @Test
    fun RaycastHit_TerrainHasNoEntity_MissIsNull_NonFiniteNeverQueries() {
        val queries = RayQueries(hitOn(null))
        val physics = SceneScriptPhysics(queries) { Vector3f() }

        assertNull(assertNotNull(physics.raycastHit(Vector3f(), Vector3f(0f, 0f, 10f))).entity)
        queries.hit = null
        assertNull(physics.raycastHit(Vector3f(), Vector3f(0f, 0f, 10f)))
        queries.queried = false
        assertNull(physics.raycastHit(Vector3f(Float.NaN, 0f, 0f), Vector3f(0f, 0f, 10f)))
        assertFalse(queries.queried)
    }

    @Test
    fun Destroy_RemovesTheEntityAndChildrenAfterEveryScriptRan() {
        val scene = Scene()
        val crate = entity("Crate").also { scene.addChild(it) }
        val lid = entity("Lid").also { crate.addChild(it) }
        val player = entity("Player").also { scene.addChild(it) }
        val seenAfterDestroy = mutableListOf<Boolean>()
        val results = mutableListOf<Boolean>()
        val breaker = object : Script {
            override fun onUpdate(ctx: ScriptContext, dt: Float) {
                val target = ctx.scene.find("Crate") ?: return
                results += ctx.scene.destroy(target)
                results += ctx.scene.destroy(target) // a second request in the same frame is harmless
                seenAfterDestroy += ctx.scene.find("Crate") != null
            }
        }
        val rt = ScriptRuntime(
            ScriptHostRegistry().apply { register(FakeHost(mapOf("b.fake" to { breaker }))) },
            sceneRoot = { scene }, readSource = { "src" },
        )

        rt.update(listOf(scripted(player, "b.fake")), 0.1f)

        assertEquals(listOf(true, true), results)
        assertEquals(listOf(true), seenAfterDestroy, "removal waits until every script ran")
        assertFalse(crate in scene.children)
        assertNull(crate.parent)
        assertTrue(crate.isDead)
        assertTrue(lid.isDead)
        assertTrue(player in scene.children)
    }

    @Test
    fun Destroy_RefusesTheRootAndEntitiesOutsideTheScene() {
        val scene = Scene()
        val player = entity("Player").also { scene.addChild(it) }
        val results = mutableListOf<Boolean>()
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) {
                results += ctx.scene.destroy(ScriptEntityImpl(scene))
                results += ctx.scene.destroy(ScriptEntityImpl(entity("Elsewhere")))
            }
        }
        val rt = ScriptRuntime(
            ScriptHostRegistry().apply { register(FakeHost(mapOf("s.fake" to { script }))) },
            sceneRoot = { scene }, readSource = { "src" },
        )

        rt.update(listOf(scripted(player, "s.fake")), 0.1f)

        assertEquals(listOf(false, false), results)
        assertTrue(player in scene.children)
        assertFalse(scene.isDead)
    }

    @Test
    fun Destroy_OwnEntity_ScriptGetsOnDestroyNextFrame() {
        val scene = Scene()
        val crate = entity("Crate").also { scene.addChild(it) }
        val calls = mutableListOf<String>()
        val script = object : Script {
            override fun onUpdate(ctx: ScriptContext, dt: Float) { calls += "update"; ctx.scene.destroy(ctx.entity) }
            override fun onDestroy(ctx: ScriptContext) { calls += "destroy" }
        }
        val rt = ScriptRuntime(
            ScriptHostRegistry().apply { register(FakeHost(mapOf("c.fake" to { script }))) },
            sceneRoot = { scene }, readSource = { "src" },
        )
        val component = scripted(crate, "c.fake")

        rt.update(listOf(component), 0.1f)
        assertTrue(crate.isDead)
        rt.update(emptyList(), 0.1f) // the system's query no longer finds the removed component

        assertEquals(listOf("update", "destroy"), calls)
    }

    @Test
    fun LuaScript_BreaksTheCrateUnderTheCrosshair() {
        val scene = Scene()
        val crate = entity("Crate").also { scene.addChild(it) }
        val camera = entity("Camera").also { scene.addChild(it) }
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        val source = """
            function onUpdate(ctx, dt)
              local hit = ctx.physics.raycastHit({x = 0, y = 0, z = 0}, {x = 0, y = 0, z = 10})
              if hit ~= nil and hit.entity ~= nil then
                local gone = ctx.scene.destroy(hit.entity)
                ctx.log.info(hit.entity.name .. " " .. string.format("%.1f %.1f", hit.distance, hit.normal.z) .. " " .. tostring(gone)
                  .. " " .. tostring(ctx.scene.destroy({id = 1})))
              end
            end
        """.trimIndent()
        val rt = ScriptRuntime(
            ScriptHostRegistry().apply { register(LuaScriptHost()) },
            services = ScriptServices(physics = SceneScriptPhysics(RayQueries(hitOn(crate))) { Vector3f() }),
            sceneRoot = { scene },
            onError = { errors += it },
            logSink = { _, m -> logs += m },
            readSource = { source },
        )

        rt.update(listOf(scripted(camera, "break.lua")), 0.1f)

        assertEquals(emptyList(), errors)
        assertTrue(logs.any { it.endsWith("Crate 4.0 -1.0 true false") }, logs.toString())
        assertTrue(crate.isDead)
        assertFalse(crate in scene.children)
    }

    @Test
    fun TypeScript_BreaksTheCrateUnderTheCrosshair() {
        val scene = Scene()
        val crate = entity("Crate").also { scene.addChild(it) }
        val camera = entity("Camera").also { scene.addChild(it) }
        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()
        val source = """
            export function onUpdate(ctx: any, dt: number) {
              const from = ctx.entity.transform.position;
              const hit = ctx.physics.raycastHit(from, ctx.entity.transform.scale);
              if (hit && hit.entity) {
                const gone = ctx.scene.destroy(hit.entity);
                ctx.log.info(hit.entity.name + " " + hit.distance.toFixed(1) + " " + gone + " " + ctx.scene.destroy({ name: "Crate" }));
              }
            }
        """.trimIndent()
        val host = TypeScriptHost()
        try {
            val rt = ScriptRuntime(
                ScriptHostRegistry().apply { register(host) },
                services = ScriptServices(physics = SceneScriptPhysics(RayQueries(hitOn(crate))) { Vector3f() }),
                sceneRoot = { scene },
                onError = { errors += it },
                logSink = { _, m -> logs += m },
                readSource = { source },
            )
            // Transform() scale is (1, 1, 1): a ray of length sqrt(3); the fake hit sits at 40% of it.
            rt.update(listOf(scripted(camera, "break.ts")), 0.1f)
        } finally {
            host.close()
        }

        assertEquals(emptyList(), errors)
        assertTrue(logs.any { it.endsWith("Crate 0.7 true false") }, logs.toString())
        assertTrue(crate.isDead)
    }
}
