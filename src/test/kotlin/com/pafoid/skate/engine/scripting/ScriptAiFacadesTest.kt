package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.events.AiStateChanged
import com.pafoid.skate.engine.events.AiTargetSpotted
import com.pafoid.skate.engine.events.NoiseEvent
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.navigation.NavPath
import com.pafoid.skate.engine.gameplay.navigation.NavPathStatus
import com.pafoid.skate.engine.gameplay.navigation.NavigationData
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptAi
import com.pafoid.skate.engine.scripting.api.ScriptAiEvents
import com.pafoid.skate.engine.scripting.api.ScriptAiStateChange
import com.pafoid.skate.engine.scripting.api.ScriptAiTargetSpotted
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptNavAgent
import com.pafoid.skate.engine.scripting.api.getComponent
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.SceneScriptNavigation
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import org.joml.Vector3f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** SCR-20: the navigation, Nav Agent and AI facades, engine AI events and script noises, on their own. */
class ScriptAiFacadesTest {

    /** Serves each path's script object. */
    private class Host(val scripts: Map<String, Script>) : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")
        override fun load(source: ScriptSource): ScriptLoadResult = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = scripts.getValue(source.path)
        })
    }

    private val scene = Scene("ai")
    private val errors = ArrayList<ScriptError>()
    private val noises = ArrayList<NoiseEvent>()

    private fun runtime(vararg scripts: Pair<String, Script>, navigation: (Vector3f) -> NavigationData? = { null }) = ScriptRuntime(
        ScriptHostRegistry().apply { register(Host(scripts.toMap())) },
        services = ScriptServices(navigation = SceneScriptNavigation(navigation), noise = { noises += it }),
        sceneRoot = { scene },
        onError = { errors += it },
        readSource = { "" },
    )

    private fun scripted(name: String, path: String): Pair<GameObject, ScriptComponent> {
        val component = ScriptComponent(path)
        val go = GameObject(name).addComponent(Transform()).addComponent(component)
        scene.addChild(go)
        return go to component
    }

    private fun guard(name: String = "Guard"): GameObject =
        GameObject(name).addComponent(Transform()).addComponent(AiComponent()).addComponent(NavAgentComponent()).also { scene.addChild(it) }

    @Test
    fun AiEvents_ReachTheHandlers_AsFacades_BeforeTheNextUpdate_AndAThrowingHandlerFailsOnlyItsScript() {
        val guard = guard()
        val player = GameObject("Player").addComponent(Transform()).also { scene.addChild(it) }
        val heard = ArrayList<String>()
        val listener = object : Script {
            override fun onCreate(ctx: ScriptContext) {
                ctx.events.on(ScriptAiEvents.STATE_CHANGED) { e -> (e as ScriptAiStateChange).let { heard += "${it.entity.name} ${it.from}->${it.to}" } }
                ctx.events.on(ScriptAiEvents.TARGET_SPOTTED) { e -> (e as ScriptAiTargetSpotted).let { heard += "${it.entity.name} sees ${it.target.name}" } }
            }
        }
        val broken = object : Script {
            var updates = 0
            override fun onCreate(ctx: ScriptContext) = ctx.events.on(ScriptAiEvents.STATE_CHANGED) { error("handler broke") }
            override fun onUpdate(ctx: ScriptContext, dt: Float) { updates++ }
        }
        val (_, a) = scripted("Listener", "a.fake")
        val (_, b) = scripted("Broken", "b.fake")
        val runtime = runtime("a.fake" to listener, "b.fake" to broken)
        runtime.update(listOf(a, b), 0.1f)
        assertEquals(1, broken.updates)

        runtime.post(AiStateChanged(guard, AiState.IDLE, AiState.ALERT))
        runtime.post(AiTargetSpotted(guard, player))
        runtime.post(NoiseEvent(Vector3f(), 1f, null))
        assertEquals(emptyList(), heard, "sent at the next update, not when posted")
        runtime.update(listOf(a, b), 0.1f)

        assertEquals(listOf("Guard IDLE->ALERT", "Guard sees Player"), heard)
        assertEquals("b.fake", errors.single().path)
        assertTrue(errors.single().message.contains("handler broke"))
        assertEquals(1, broken.updates, "the broken script is disabled; the listener runs on")
    }

    @Test
    fun PostedEvents_AreDropped_WhenPlayStops() {
        val heard = ArrayList<Any?>()
        val listener = object : Script {
            override fun onCreate(ctx: ScriptContext) = ctx.events.on(ScriptAiEvents.STATE_CHANGED) { heard += it }
        }
        val (_, a) = scripted("Listener", "a.fake")
        val runtime = runtime("a.fake" to listener)
        runtime.post(AiStateChanged(guard(), AiState.IDLE, AiState.ALERT))
        runtime.stop()
        runtime.update(listOf(a), 0.1f)
        assertEquals(emptyList(), heard)
    }

    @Test
    fun PublishNoise_ComesFromTheScriptsEntity_AndIgnoresBadInput() {
        val script = object : Script {
            override fun onCreate(ctx: ScriptContext) {
                ctx.events.publishNoise(Vector3f(1f, 0f, 2f), 6f)
                ctx.events.publishNoise(Vector3f(Float.NaN, 0f, 0f), 6f)
                ctx.events.publishNoise(Vector3f(), 0f)
                ctx.events.publishNoise(Vector3f(), Float.POSITIVE_INFINITY)
            }
        }
        val (go, component) = scripted("Bell", "a.fake")
        runtime("a.fake" to script).update(listOf(component), 0.1f)

        val noise = noises.single()
        assertSame(go, noise.source)
        assertEquals(Vector3f(1f, 0f, 2f), noise.position)
        assertEquals(6f, noise.loudness)
    }

    @Test
    fun Navigation_AnswersFromTheGridUnderTheStart_AndNothingWithoutOne() {
        val asked = ArrayList<Vector3f>()
        val grid = object : NavigationData {
            override fun findPath(from: Vector3f, to: Vector3f) = NavPath(listOf(Vector3f(from), Vector3f(3f, 0f, 0f), Vector3f(to)), NavPathStatus.PARTIAL)
            override fun nearestWalkable(position: Vector3f, maxDistance: Float, dest: Vector3f) = if (maxDistance >= 1f) dest.set(position.x, 0f, position.z) else null
            override fun raycast(from: Vector3f, to: Vector3f) = true
            override fun isWalkable(position: Vector3f) = position.y == 0f
        }
        val nav = SceneScriptNavigation { asked += Vector3f(it); grid }

        val path = nav.findPath(Vector3f(0f, 0f, 0f), Vector3f(3f, 0f, 4f))
        assertEquals("PARTIAL", path.status)
        assertFalse(path.complete)
        assertEquals(listOf(Vector3f(), Vector3f(3f, 0f, 0f), Vector3f(3f, 0f, 4f)), path.points)
        assertEquals(7f, path.length, 1e-5f)
        assertEquals(Vector3f(2f, 0f, 2f), nav.nearestWalkable(Vector3f(2f, 1f, 2f), 2f))
        assertNull(nav.nearestWalkable(Vector3f(2f, 1f, 2f), 0.5f))
        assertTrue(nav.isWalkable(Vector3f()))

        asked.clear()
        assertEquals("FAILED", nav.findPath(Vector3f(Float.NaN), Vector3f()).status)
        assertNull(nav.nearestWalkable(Vector3f(Float.POSITIVE_INFINITY), 2f))
        assertFalse(nav.isWalkable(Vector3f(Float.NaN)))
        assertEquals(emptyList(), asked, "bad input never reaches the grid")

        val none = SceneScriptNavigation { null }
        val failed = none.findPath(Vector3f(), Vector3f(1f))
        assertEquals("FAILED", failed.status)
        assertEquals(emptyList(), failed.points)
        assertNull(none.nearestWalkable(Vector3f(), 5f))
    }

    @Test
    fun NavAgent_Destination_Target_AndStop() {
        val runner = GameObject("Runner").addComponent(Transform()).addComponent(NavAgentComponent()).also { scene.addChild(it) }
        val player = GameObject("Player").addComponent(Transform()).also { scene.addChild(it) }
        val component = runner.getComponent<NavAgentComponent>()!!
        val agent = ScriptEntityImpl(runner).getComponent<ScriptNavAgent>()!!

        assertNull(agent.destination)
        assertTrue(agent.setDestination(Vector3f(1f, 0f, 2f), run = true))
        assertEquals(Vector3f(1f, 0f, 2f), agent.destination)
        assertTrue(component.run)
        assertFalse(agent.setDestination(Vector3f(Float.NaN), run = false))

        agent.target = ScriptEntityImpl(player)
        assertEquals("Player", component.targetName)
        assertEquals("Player", agent.target?.name)
        assertNull(agent.destination, "following: no fixed destination")

        agent.destination = Vector3f(4f, 0f, 4f)
        assertEquals("", component.targetName, "a destination ends the following")
        assertEquals(Vector3f(4f, 0f, 4f), component.state.destination)

        agent.speed = -3f
        assertEquals(0f, component.speed)
        agent.destination = null
        assertFalse(component.state.hasDestination)
        assertEquals("IDLE", agent.status)
    }

    @Test
    fun Ai_ReadsItsBrain_AlertsAndForcesStates() {
        val guard = guard()
        val player = GameObject("Player").addComponent(Transform()).also { scene.addChild(it) }
        val component = guard.getComponent<AiComponent>()!!
        val ai = ScriptEntityImpl(guard).getComponent<ScriptAi>()!!
        component.state = AiState.CHASE
        component.target = player
        component.lastKnownPosition[2] = 7f

        assertEquals("CHASE", ai.state)
        assertEquals("Player", ai.target?.name)
        assertEquals(Vector3f(0f, 0f, 7f), ai.lastKnownPosition)
        ai.faction = "bandits"
        assertEquals("bandits", component.faction)

        assertTrue(ai.alert(ScriptEntityImpl(player)))
        assertSame(player, component.brain.given)
        assertTrue(ai.forceState("flee"))
        assertEquals(AiState.FLEE, component.brain.forced)
        assertFalse(ai.forceState("DEAD"))
        assertFalse(ai.forceState("sleep"))
        assertEquals(AiState.FLEE, component.brain.forced, "refused names change nothing")
    }

    @Test
    fun TypeScript_SeesTheSameFacades() {
        val guard = guard()
        val player = GameObject("Player").addComponent(Transform()).also { scene.addChild(it) }
        val (_, component) = scripted("Director", "director.ts")
        val source = """
            export function onCreate(ctx: any) {
              ctx.events.on("ai.target_spotted", (e: any) => ctx.log.info("spotted " + e.entity.name + " " + e.target.name));
              const path = ctx.navigation.findPath({ x: 0, y: 0, z: 0 }, { x: 1, y: 0, z: 0 });
              const agent = ctx.scene.find("Guard").getComponent("NavAgent");
              agent.setDestination({ x: 2, y: 0, z: 3 }, true);
              const ai = ctx.scene.find("Guard").getComponent("Ai");
              ctx.log.info([path.status, path.points.length, agent.destination.z, agent.run, ai.state, ai.forceState("chase"), ai.alert(ctx.scene.find("Player"))].join(" "));
              ctx.events.publishNoise({ x: 1, y: 2, z: 3 }, 4);
            }
        """.trimIndent()
        val logs = ArrayList<String>()
        val host = TypeScriptHost()
        try {
            val runtime = ScriptRuntime(
                ScriptHostRegistry().apply { register(host) },
                services = ScriptServices(noise = { noises += it }),
                sceneRoot = { scene },
                onError = { errors += it },
                logSink = { _: LogLevel, m: String -> logs += m.substringAfter("] ") },
                readSource = { source },
            )
            runtime.update(listOf(component), 0.1f)
            runtime.post(AiTargetSpotted(guard, player))
            runtime.update(listOf(component), 0.1f)
        } finally {
            host.close()
        }

        assertEquals(emptyList(), errors)
        assertEquals(listOf("FAILED 0 3 true IDLE true true", "spotted Guard Player"), logs)
        val ai = guard.getComponent<AiComponent>()!!
        assertEquals(AiState.CHASE, ai.brain.forced)
        assertSame(player, ai.brain.given)
        assertEquals(Vector3f(1f, 2f, 3f), noises.single().position)
    }
}
