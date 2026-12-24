package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.gameplay.camera.CameraSettings
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.tan
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A script on a chase camera looks back while a key is held and widens the view with speed, in each language. */
class ScriptChaseCameraTest {
    enum class Chase(val path: String, val source: String, val host: () -> ScriptHost) {
        KOTLIN(
            "chase.kts",
            """
            onCreate { ctx ->
                val cam = ctx.entity.getComponent<ScriptFollowCamera>()!!
                val before = cam.fov
                cam.fov = 50f
                cam.speedFov = 10f
                cam.speedFovAt = 20f
                cam.lookAhead = 0.5f
                cam.lookAheadMax = 8f
                cam.maxTrail = 0.25f
                val view = listOf(cam.fov, cam.speedFov, cam.speedFovAt, cam.lookAhead, cam.lookAheadMax, cam.maxTrail)
                ctx.log.info("" + (before + view.sum()).toInt())
            }
            onUpdate { ctx, _ ->
                val cam = ctx.entity.getComponent<ScriptFollowCamera>()!!
                cam.yawOffset = if (ctx.input.isActionDown("look.back")) 180f else 0f
                cam.distance = if (cam.yawOffset == 180f) 6f else 4f
                if (cam.yawOffset == 180f) ctx.log.info("" + cam.currentFov)
            }
            """.trimIndent(),
            ::KotlinScriptHost,
        ),
        LUA(
            "chase.lua",
            """
            function onCreate(ctx)
              local cam = ctx.entity.getComponent("FollowCamera")
              local before = cam.fov
              cam.fov = 50
              cam.speedFov = 10
              cam.speedFovAt = 20
              cam.lookAhead = 0.5
              cam.lookAheadMax = 8
              cam.maxTrail = 0.25
              local sum = before + cam.fov + cam.speedFov + cam.speedFovAt + cam.lookAhead + cam.lookAheadMax + cam.maxTrail
              ctx.log.info(tostring(math.floor(sum)))
            end
            function onUpdate(ctx, dt)
              local cam = ctx.entity.getComponent("FollowCamera")
              cam.yawOffset = ctx.input.isActionDown("look.back") and 180 or 0
              cam.distance = cam.yawOffset == 180 and 6 or 4
              if cam.yawOffset == 180 then ctx.log.info(tostring(cam.currentFov)) end
            end
            """.trimIndent(),
            ::LuaScriptHost,
        ),
        TYPESCRIPT(
            "chase.ts",
            """
            export function onCreate(ctx: any) {
              const cam = ctx.entity.getComponent("FollowCamera");
              const before = cam.fov;
              cam.fov = 50;
              cam.speedFov = 10;
              cam.speedFovAt = 20;
              cam.lookAhead = 0.5;
              cam.lookAheadMax = 8;
              cam.maxTrail = 0.25;
              const sum = before + cam.fov + cam.speedFov + cam.speedFovAt + cam.lookAhead + cam.lookAheadMax + cam.maxTrail;
              ctx.log.info("" + Math.floor(sum));
            }
            export function onUpdate(ctx: any, dt: number) {
              const cam = ctx.entity.getComponent("FollowCamera");
              cam.yawOffset = ctx.input.isActionDown("look.back") ? 180 : 0;
              cam.distance = cam.yawOffset === 180 ? 6 : 4;
              if (cam.yawOffset === 180) ctx.log.info("" + cam.currentFov);
            }
            """.trimIndent(),
            ::TypeScriptHost,
        ),
    }

    @ParameterizedTest
    @EnumSource
    fun Script_LooksBackWhileHeld_AndWidensThePlayersViewWithSpeed(chase: Chase) {
        var lookBack = false
        var player = CameraSettings.DEFAULT
        val input = mockk<ScriptInput>(relaxed = true)
        every { input.isActionDown("look.back") } answers { lookBack }
        val car = FakeBodyHandle()
        val lens = CameraComponent(fov = AUTHORED)
        val view = Transform()
        val script = ScriptComponent(chase.path)
        val scene = Scene("Track").apply { isRunning = true }
        scene.addChild(carWith(car))
        scene.addChild(
            GameObject("Camera").addComponent(view).addComponent(lens)
                .addComponent(FollowCameraComponent(targetName = "Car", distance = 4f)).addComponent(script),
        )
        val problems = mutableListOf<String>()
        val logs = mutableListOf<String>()
        val host = chase.host()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            ScriptServices(input = input),
            sceneRoot = { scene },
            onError = { problems += it.message },
            logSink = { _, m -> logs += m.substringAfter("] ") },
            readSource = { if (it == chase.path) chase.source else null },
        )
        val camera = FollowCameraSystem(playerSettings = { player }).apply { init(scene) }
        fun frames(count: Int) = repeat(count) {
            runtime.update(listOf(script), DT)
            camera.update(DT)
        }
        try {
            frames(1)
            assertEquals(emptyList(), problems)
            assertEquals(listOf("133"), logs, "the values read back, and the scene's field of view before them")
            assertEquals(50f, lens.fov, 1e-3f)
            assertEquals(-1f, Vector3f(view.translation).normalize().z, 0.3f, "behind the car")
            val behind = view.rotation.y

            car.linearVelocity = Vector3f(0f, 0f, 20f)
            frames(2)
            assertTrue(lens.fov in 50.01f..55f, "eases to ${lens.fov}")
            frames(300)
            assertEquals(60f, lens.fov, 0.05f)

            lookBack = true
            frames(1)
            assertEquals(behind + 180f, view.rotation.y, 1e-3f)
            assertEquals(60f, logs.last().toFloat(), 0.05f, "the script reads the widened view")
            assertTrue(view.translation.z in 3f..5f, "in front of the car, easing out: ${view.translation.z}")
            lookBack = false
            frames(1)
            assertEquals(behind, view.rotation.y, 1e-3f)
            assertTrue(view.translation.z < -3f)

            player = CameraSettings(fov = 90f)
            frames(1)
            assertEquals(halfTan(60f) / halfTan(AUTHORED), halfTan(lens.fov) / halfTan(90f), 2e-3)

            scene.isRunning = false
            camera.update(DT)
            assertEquals(AUTHORED, lens.fov, "Stop gives the scene's field of view back")
        } finally {
            host.close()
        }
    }

    private fun carWith(body: FakeBodyHandle) =
        GameObject("Car").addComponent(Transform()).addComponent(RigidBody3D(80f).apply { rawBody = body })

    private fun halfTan(degrees: Float) = tan(Math.toRadians(degrees.toDouble()) / 2.0)

    private companion object {
        const val DT = 1f / 60f
        const val AUTHORED = 45f
    }
}
