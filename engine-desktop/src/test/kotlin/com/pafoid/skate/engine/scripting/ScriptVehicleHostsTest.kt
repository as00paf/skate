package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals

/** `ScriptVehicle.rpm` and `gear` read the same in every script language. */
class ScriptVehicleHostsTest {
    private val logger = LoggerService()
    private val vehicle = VehicleComponent()

    private fun start(host: ScriptHost, path: String, source: String): ScriptingSystem {
        val scripting = ScriptingSystem(
            logger, EventSystem(),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val scene = Scene("Level1")
        val car = GameObject("Car").addComponent(Transform()).addComponent(vehicle)
        scene.addChild(car.addComponent(ScriptComponent(path)))
        scripting.init(scene)
        scene.isRunning = true
        return scripting
    }

    private fun said() = logger.logs.map { it.message.substringAfter("] ") }

    private fun checkReadsRpmAndGear(host: ScriptHost, path: String, source: String) {
        val scripting = start(host, path, source)
        for ((rpm, gear) in listOf(0f to 0, 3250.5f to 3, 1800f to -1)) {
            vehicle.engineRpm = rpm
            vehicle.currentGear = gear
            scripting.update(1f / 60f)
        }

        val said = said()
        val expected = listOf(
            "T rpm=0 half=false gear=0 N",
            "T rpm=3250 half=true gear=3 D",
            "T rpm=1800 half=false gear=-1 R",
        )
        assertEquals(expected, said.filter { it.startsWith("T ") }, said.toString())
        assertEquals(1800f to -1, vehicle.engineRpm to vehicle.currentGear, "read only")
    }

    @Test
    fun Kotlin_ReadsRpmAndGear() = checkReadsRpmAndGear(
        KotlinScriptHost(), "car.kts",
        """
        onUpdate { ctx, _ ->
            val car = ctx.entity.getComponent<ScriptVehicle>() ?: return@onUpdate
            val name = if (car.gear < 0) "R" else if (car.gear == 0) "N" else "D"
            ctx.log.info("T rpm=${'$'}{car.rpm.toInt()} half=${'$'}{car.rpm % 1f == 0.5f} gear=${'$'}{car.gear} ${'$'}name")
        }
        """.trimIndent(),
    )
}
