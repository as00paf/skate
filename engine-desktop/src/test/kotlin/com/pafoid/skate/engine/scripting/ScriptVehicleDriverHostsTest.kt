package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.DrivingPathComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.VehicleDriverComponent
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.gameplay.MotionMath
import com.pafoid.skate.engine.gameplay.vehicle.VehicleDriverSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.test.assertEquals

/** A race script: cars on the grid, one put back on the road, and the race started again. */
class ScriptVehicleDriverHostsTest {
    enum class Race(val path: String, val source: String, val host: () -> ScriptHost) {
        KOTLIN(
            "race.kts",
            """
            import kotlin.math.atan2
            import kotlin.math.roundToInt

            var frame = 0

            fun toGrid(ctx: ScriptContext, offset: Float) {
                val line = ctx.scene.find("Track")?.getComponent<ScriptDrivingPath>() ?: return
                val place = line.pointAt(-8f, offset) ?: return
                val way = line.directionAt(-8f) ?: return
                val yaw = Math.toDegrees(atan2(way.x, way.z).toDouble()).toFloat()
                ctx.entity.getComponent<ScriptRigidBody>()?.teleport(place, Vector3f(0f, yaw, 0f))
            }

            onCreate { ctx ->
                val driver = ctx.entity.getComponent<ScriptVehicleDriver>() ?: return@onCreate
                driver.path = ctx.scene.find("Track")
                driver.skill = 2f
                driver.driving = false
                toGrid(ctx, 3f)
            }

            onUpdate { ctx, _ ->
                frame++
                val driver = ctx.entity.getComponent<ScriptVehicleDriver>() ?: return@onUpdate
                val line = driver.path?.getComponent<ScriptDrivingPath>() ?: return@onUpdate
                val place = line.distanceAt(line.pointAt(20f) ?: return@onUpdate) ?: return@onUpdate
                ctx.log.info("T ${'$'}{driver.lap} ${'$'}{driver.distance.roundToInt()} of ${'$'}{line.length.roundToInt()} at ${'$'}{place.roundToInt()}")
                if (frame == $PUT_BACK) ctx.log.info("T back ${'$'}{driver.putBack()}")
                if (frame == $RESTART) {
                    toGrid(ctx, -3f)
                    driver.lap = 0
                    driver.driving = true
                }
            }
            """.trimIndent(),
            ::KotlinScriptHost,
        ),
        LUA(
            "race.lua",
            """
            local frame = 0
            local function round(x) return math.floor(x + 0.5) end

            local function toGrid(ctx, offset)
              local line = ctx.scene.find("Track").getComponent("DrivingPath")
              local way = line.directionAt(-8)
              local turned = { x = 0, y = math.deg(math.atan2(way.x, way.z)), z = 0 }
              ctx.entity.getComponent("RigidBody").teleport(line.pointAt(-8, offset), turned)
            end

            function onCreate(ctx)
              local driver = ctx.entity.getComponent("VehicleDriver")
              driver.path = ctx.scene.find("Track")
              driver.skill = 2
              driver.driving = false
              toGrid(ctx, 3)
            end

            function onUpdate(ctx, dt)
              frame = frame + 1
              local driver = ctx.entity.getComponent("VehicleDriver")
              local line = driver.path.getComponent("DrivingPath")
              local place = line.distanceAt(line.pointAt(20))
              ctx.log.info("T " .. driver.lap .. " " .. round(driver.distance) .. " of " .. round(line.length) .. " at " .. round(place))
              if frame == $PUT_BACK then ctx.log.info("T back " .. tostring(driver.putBack())) end
              if frame == $RESTART then
                toGrid(ctx, -3)
                driver.lap = 0
                driver.driving = true
              end
            end
            """.trimIndent(),
            ::LuaScriptHost,
        ),
        TYPESCRIPT(
            "race.ts",
            """
            let frame = 0;

            function toGrid(ctx: any, offset: number) {
              const line = ctx.scene.find("Track").getComponent("DrivingPath");
              const way = line.directionAt(-8);
              const yaw = Math.atan2(way.x, way.z) * 180 / Math.PI;
              ctx.entity.getComponent("RigidBody").teleport(line.pointAt(-8, offset), { x: 0, y: yaw, z: 0 });
            }

            export function onCreate(ctx: any) {
              const driver = ctx.entity.getComponent("VehicleDriver");
              driver.path = ctx.scene.find("Track");
              driver.skill = 2;
              driver.driving = false;
              toGrid(ctx, 3);
            }

            export function onUpdate(ctx: any, dt: number) {
              frame++;
              const driver = ctx.entity.getComponent("VehicleDriver");
              const line = driver.path.getComponent("DrivingPath");
              const place = line.distanceAt(line.pointAt(20));
              ctx.log.info(`T ${'$'}{driver.lap} ${'$'}{Math.round(driver.distance)} of ${'$'}{Math.round(line.length)} at ${'$'}{Math.round(place)}`);
              if (frame === $PUT_BACK) ctx.log.info(`T back ${'$'}{driver.putBack()}`);
              if (frame === $RESTART) {
                toGrid(ctx, -3);
                driver.lap = 0;
                driver.driving = true;
              }
            }
            """.trimIndent(),
            ::TypeScriptHost,
        ),
    }

    private val body = FakeBodyHandle()
    private val path = DrivingPathComponent()
    private val driver = VehicleDriverComponent(drivingPath = "Elsewhere")
    private val transform = Transform()
    private val script = ScriptComponent()
    private val drivers = VehicleDriverSystem(::teleport)
    private val scene = Scene("Race")
    private val logs = mutableListOf<String>()

    private fun teleport(go: GameObject) {
        val pose = requireNotNull(go.getComponent<Transform>())
        body.setLocation(pose.translation)
        body.setRotation(Quaternionf().rotationY(Math.toRadians(pose.rotation.y.toDouble()).toFloat()))
    }

    private fun onTheLine(distance: Float): Vector3f = requireNotNull(path.line).pointAt(distance)

    @ParameterizedTest
    @EnumSource
    fun Driver_IsPutOnTheGridAndBackOnTheRoadAndRestarted(race: Race) {
        val track = GameObject("Track").addComponent(Transform()).addComponent(path)
        for (i in 0 until 12) {
            val angle = (2.0 * PI * i / 12).toFloat()
            track.addChild(
                GameObject("Point_$i").addComponent(Transform(Vector3f(30f * cos(angle), 0f, -30f * sin(angle)))),
            )
        }
        script.path = race.path
        scene.addChild(track)
        scene.addChild(
            GameObject("Car").addComponent(transform).addComponent(VehicleComponent()).addComponent(driver)
                .addComponent(RigidBody3D(100f).apply { rawBody = body }).addComponent(script),
        )
        SystemManager().apply { addSystem(drivers); loadScene(scene); start() }
        val host = race.host()
        try {
            play(host, race)
        } finally {
            host.close()
        }
        val length = requireNotNull(path.line).length.roundToInt()
        val expected = listOf(
            "T 0 0 of $length at 20",
            "T 1 4 of $length at 20",
            "T back true",
            "T 1 4 of $length at 20",
            "T 0 ${length - 8} of $length at 20",
        )
        assertEquals(expected, logs)
        assertEquals(1f to true, driver.skill to driver.driving)
    }

    private fun play(host: ScriptHost, race: Race) {
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            ScriptServices(teleport = ::teleport),
            sceneRoot = { scene },
            onError = { logs += it.toString() },
            logSink = { _, message -> logs += message.substringAfter("] ") },
            readSource = { race.source },
        )
        fun frame() {
            runtime.update(listOf(script), DT)
            drivers.fixedUpdate(DT)
        }

        frame()
        assertOnTheGrid(offset = 3f)
        body.setLocation(onTheLine(4f).add(2f, 0f, 0f))
        drivers.fixedUpdate(DT)

        frame()
        assertEquals(0f, body.location.distance(onTheLine(4f).setComponent(1, body.location.y)), 0.3f, "put back")

        frame()
        assertOnTheGrid(offset = -3f)
        frame()
    }

    private fun assertOnTheGrid(offset: Float) {
        val yaw = requireNotNull(path.line).yawAt(-8f)
        val right = MotionMath.directionOfYaw(yaw - (PI / 2.0).toFloat())
        assertEquals(0f, body.location.distance(onTheLine(-8f).fma(offset, right)), 0.01f, "$offset m to the right")
        assertEquals(1f, Vector3f(0f, 0f, 1f).rotate(body.rotation).dot(MotionMath.directionOfYaw(yaw)), 0.01f)
    }

    private companion object {
        const val DT = 1f / 60f
        const val PUT_BACK = 2
        const val RESTART = 3
    }
}
