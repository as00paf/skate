package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScatterItem
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptScatterItem
import com.pafoid.skate.engine.scripting.api.getComponent
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.terrain.scatter.ScatterItemKey
import com.pafoid.skate.engine.terrain.scatter.ScatterRecordKind
import com.pafoid.skate.engine.terrain.scatter.ScatterStateStore
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ScriptScatterItemTest {

    private class FakeHost(val script: Script) : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = script
        })
    }

    /** A terrain at x = 100 with crates the way streaming spawns them in Play: runtime-only, bound to the store. */
    private class Island {
        val scene = Scene("Island")
        val store = ScatterStateStore()
        val ground = GameObject("Terrain").addComponent(Transform()).also {
            scene.addChild(it)
            it.requireComponent<Transform>().worldMatrix.translation(100f, 0f, 0f)
        }

        fun crate(ordinal: Int): GameObject = GameObject("Crate $ordinal").apply {
            addComponent(Transform(Vector3f(-8f, 0.5f, -4f)))
            isRuntimeOnly = true
            ground.addChild(this)
            ScatterItem.of(this).bind(key(ordinal), "BreakableCrate.prefab", -8f, -4f, null, store) { 12f }
        }

        fun key(ordinal: Int) = ScatterItemKey("breakableCrates0", 1, 1, ordinal)

        val errors = mutableListOf<ScriptError>()
        val logs = mutableListOf<String>()

        fun run(host: ScriptHost, source: String, path: String, on: GameObject) {
            val component = ScriptComponent(path).also { on.addComponent(it) }
            ScriptRuntime(
                ScriptHostRegistry().apply { register(host) },
                services = ScriptServices(),
                sceneRoot = { scene },
                onError = { errors += it },
                logSink = { _, m -> logs += m },
                readSource = { source },
            ).update(listOf(component), 0.1f)
        }
    }

    private fun assertDetached(island: Island, crate: GameObject) {
        assertSame(island.scene, crate.parent)
        assertFalse(crate.isRuntimeOnly, "a saved scene object now")
        assertNull(crate.getComponent<ScatterItem>())
        assertEquals(92f, crate.requireComponent<Transform>().translation.x, 1e-4f, "same world position")
    }

    @Test
    fun ScriptDetach_IsRecordedTheSameAsAGameplayDetach() {
        val island = Island()
        val byGameplay = island.crate(0)
        val byScript = island.crate(1)
        val results = mutableListOf<Any>()
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) {
                val item = ctx.entity.getComponent<ScriptScatterItem>().orFail()
                results += item.ruleId
                results += item.isRecording
                results += item.detach()
                results += item.detach()
                results += ctx.entity.hasComponent(ScriptScatterItem::class)
            }
        }

        assertTrue(byGameplay.requireComponent<ScatterItem>().detach())
        island.run(FakeHost(script), "src", "pick.fake", byScript)

        assertEquals(emptyList(), island.errors)
        assertEquals<List<Any>>(listOf("breakableCrates0", true, true, false, false), results, "a second detach does nothing")
        assertEquals(ScatterRecordKind.TAKEN, island.store.record(island.key(1))?.kind)
        assertEquals(island.store.record(island.key(0)), island.store.record(island.key(1)), "the same record as gameplay's")
        assertDetached(island, byGameplay)
        assertDetached(island, byScript)
    }

    @Test
    fun AnEntityThatIsNoScatterItem_HasNoFacade() {
        val island = Island()
        val rock = GameObject("Rock").addComponent(Transform()).also { island.scene.addChild(it) }
        var item: ScriptScatterItem? = null
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) { item = ctx.entity.getComponent<ScriptScatterItem>() }
        }

        island.run(FakeHost(script), "src", "rock.fake", rock)

        assertNull(item)
        assertEquals(emptyList(), island.errors)
    }

    @Test
    fun InEditMode_DetachStillMovesTheItem_ButRecordsNothing() {
        val island = Island()
        val preview = island.crate(2).apply {
            requireComponent<ScatterItem>().bind(island.key(2), "BreakableCrate.prefab", -8f, -4f, null, null) { 0f }
        }
        val results = mutableListOf<Boolean>()
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) {
                val item = ctx.entity.getComponent<ScriptScatterItem>().orFail()
                results += item.isRecording
                results += item.detach()
            }
        }

        island.run(FakeHost(script), "src", "pick.fake", preview)

        assertEquals(listOf(false, true), results)
        assertNull(island.store.record(island.key(2)))
    }
}
