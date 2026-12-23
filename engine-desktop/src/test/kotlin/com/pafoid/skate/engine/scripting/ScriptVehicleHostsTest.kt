package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WheelState
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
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

    @Test
    fun Lua_ReadsRpmAndGear() = checkReadsRpmAndGear(
        LuaScriptHost(), "car.lua",
        """
        function onUpdate(ctx, dt)
          local car = ctx.entity.getComponent("Vehicle")
          pcall(function() car.rpm = 9; car.gear = 9 end)
          local name = car.gear < 0 and "R" or car.gear == 0 and "N" or "D"
          ctx.log.info("T rpm=" .. math.floor(car.rpm) .. " half=" .. tostring(car.rpm % 1 == 0.5) .. " gear=" .. car.gear .. " " .. name)
        end
        """.trimIndent(),
    )

    @Test
    fun TypeScript_ReadsRpmAndGear() = typeScript { host ->
        checkReadsRpmAndGear(
            host, "car.ts",
            """
            export function onUpdate(ctx: any, dt: number) {
              const car = ctx.entity.getComponent("Vehicle");
              try { car.rpm = 9; } catch (e) { }
              try { car.gear = 9; } catch (e) { }
              const name = car.gear < 0 ? "R" : car.gear === 0 ? "N" : "D";
              ctx.log.info("T rpm=" + Math.floor(car.rpm) + " half=" + (car.rpm % 1 === 0.5) + " gear=" + car.gear + " " + name);
            }
            """.trimIndent(),
        )
    }

    @Test
    fun TypeScript_DrivesTheVehicleAndReadsItsWheels() = typeScript { host ->
        val front = WheelState().apply { grounded = true; compression = 0.25f; contactSurface = "asphalt" }
        front.contactPoint.set(0f, 0f, 3f)
        vehicle.wheelStates = listOf(front, WheelState(), WheelState(), WheelState())
        start(
            host, "car.ts",
            """
            export function onUpdate(ctx: any, dt: number) {
              const car = ctx.entity.getComponent("Vehicle");
              car.throttle = 0.5;
              car.steering = -0.25;
              car.brake = 2;
              car.handBrake = car.wheels[0].grounded ? 0.75 : 0;
              const [w0, w1] = car.wheels;
              ctx.log.info(`T ${'$'}{car.throttle} ${'$'}{car.speed} ${'$'}{car.forward.z} ${'$'}{car.groundedWheels} ${'$'}{car.wheels.length}`);
              ctx.log.info(`T ${'$'}{w0.compression} ${'$'}{w0.contactSurface} ${'$'}{w0.contactPoint.z} ${'$'}{w1.contactPoint} ${'$'}{w1.contactSurface}`);
            }
            """.trimIndent(),
        ).update(1f / 60f)

        val expected = listOf("T 0.5 0 1 1 4", "T 0.25 asphalt 3 null null")
        assertEquals(expected, said().filter { it.startsWith("T ") }, said().toString())
        val inputs = listOf(vehicle.throttle, vehicle.steering, vehicle.brake, vehicle.handBrake)
        assertEquals(listOf(0.5f, -0.25f, 1f, 0.75f), inputs)
    }

    private fun typeScript(check: (ScriptHost) -> Unit) {
        val host = TypeScriptHost()
        try {
            check(host)
        } finally {
            host.close()
        }
    }
}
