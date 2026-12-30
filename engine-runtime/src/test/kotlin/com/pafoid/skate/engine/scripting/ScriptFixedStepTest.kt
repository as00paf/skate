package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.SystemPhase
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.util.concurrent.Executor

/** `onFixedUpdate` runs once before each physics step, whatever the rate and however late the frame. */
class ScriptFixedStepTest {
    private val calls = mutableListOf<String>()
    private val steps = mutableListOf<Float>()
    private val manager = SystemManager()

    private inner class Physics : System() {
        override val phase = SystemPhase.FIXED_UPDATE

        override fun fixedUpdate(fixedDt: Float) {
            calls += "physics"
        }
    }

    private inner class Probe : Script {
        override fun onCreate(ctx: ScriptContext) {
            steps += ctx.time.fixedDeltaTime
        }

        override fun onFixedUpdate(ctx: ScriptContext, dt: Float) {
            calls += "script"
            steps += listOf(dt, ctx.time.fixedDeltaTime, ctx.time.deltaTime)
        }
    }

    private inner class Host : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")

        override fun load(source: ScriptSource) = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = Probe()
        })
    }

    private fun play(rate: Int) {
        manager.fixedTimeStep = 1f / rate
        manager.addSystem(Physics())
        manager.addSystem(
            ScriptingSystem(
                compileExecutor = Executor(Runnable::run),
                readBytes = { "source".toByteArray() },
                hosts = ScriptHostRegistry().apply { register(Host()) },
            ),
        )
        val scene = Scene()
        scene.addChild(GameObject("Probe").addComponent(Transform()).addComponent(ScriptComponent("a.fake")))
        manager.loadScene(scene)
        manager.start()
        scene.isRunning = true
        manager.update(0f)
    }

    private fun pairs(count: Int) = List(count) { listOf("script", "physics") }.flatten()

    @ParameterizedTest
    @ValueSource(ints = [30, 60, 120])
    fun EachPhysicsStep_ComesAfterOneFixedUpdate_AtTheProjectsRate(rate: Int) {
        play(rate)

        repeat(60) { manager.update(FRAME) }

        assertEquals(pairs(rate), calls)
        assertEquals(setOf(1f / rate), steps.toSet())
    }

    @ParameterizedTest
    @ValueSource(ints = [30, 60, 120])
    fun SlowFrame_CatchesUpNoMoreStepsThanPhysics(rate: Int) {
        play(rate)
        manager.maxFixedSteps = 2

        manager.update(1f)
        assertEquals(pairs(2), calls)

        calls.clear()
        manager.update(0f)
        manager.update(0f)
        assertEquals(pairs(1), calls, "the rest of the slow frame is dropped")
    }

    @Test
    fun RateChangedInPlay_AppliesToTheNextStep() {
        play(60)

        manager.fixedTimeStep = 1f / 120f
        repeat(60) { manager.update(FRAME) }

        assertEquals(pairs(120), calls)
    }

    private companion object {
        const val FRAME = 1f / 60f
    }
}
