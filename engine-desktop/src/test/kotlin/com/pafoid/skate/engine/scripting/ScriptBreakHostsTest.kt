package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.DestructionSystem
import com.pafoid.skate.engine.ecs.systems.HealthSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.NoFacadeEnv
import com.pafoid.skate.engine.scripting.runtime.PhysicsEventBindings
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import java.util.concurrent.Executor
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Scripts hear once that a destructible prop broke, and can ask a prop whether it is broken. */
class ScriptBreakHostsTest {

    enum class Language(val path: String, val source: String, val host: () -> ScriptHost) {
        KOTLIN(
            "watch.kts",
            """
            var crate: ScriptEntity? = null
            fun broken() = crate?.getComponent(ScriptDestructible::class)?.broken
            onCreate { ctx ->
                crate = ctx.scene.find("Crate")
                ctx.log.info("broken ${'$'}{broken()}")
                ctx.events.on("physics.fractured") { e ->
                    val b = e as ScriptBreak
                    val hard = b.impulse > 20f
                    val low = b.point.y < 1f
                    ctx.log.info("${'$'}{b.target.name} by ${'$'}{b.attacker?.name} ${'$'}hard ${'$'}low ${'$'}{b.surface}")
                    ctx.log.info("broken ${'$'}{broken()}")
                }
            }
            """.trimIndent(),
            ::KotlinScriptHost,
        ),
        LUA(
            "watch.lua",
            """
            local crate
            local function broken() return tostring(crate.getComponent("Destructible").broken) end
            function onCreate(ctx)
              crate = ctx.scene.find("Crate")
              ctx.log.info("broken " .. broken())
              ctx.events.on("physics.fractured", function(b)
                local by = b.attacker and b.attacker.name or "null"
                local hard, low = tostring(b.impulse > 20), tostring(b.point.y < 1)
                ctx.log.info(b.target.name .. " by " .. by .. " " .. hard .. " " .. low .. " " .. b.surface)
                ctx.log.info("broken " .. broken())
              end)
            end
            """.trimIndent(),
            ::LuaScriptHost,
        ),
        TYPESCRIPT(
            "watch.ts",
            """
            export function onCreate(ctx: any) {
              const crate = ctx.scene.find("Crate");
              const broken = () => crate.getComponent("Destructible").broken;
              ctx.log.info("broken " + broken());
              ctx.events.on("physics.fractured", (b: any) => {
                const by = b.attacker ? b.attacker.name : "null";
                ctx.log.info(b.target.name + " by " + by + " " + (b.impulse > 20) + " " + (b.point.y < 1) + " " + b.surface);
                ctx.log.info("broken " + broken());
              });
            }
            """.trimIndent(),
            ::TypeScriptHost,
        ),
    }

    private class World(language: Language, backend: PhysicsBackend) : AutoCloseable {
        val events = EventSystem()
        val scene = Scene("Level1")
        val crate: GameObject = GameObject("Crate").addComponent(Transform(Vector3f(0f, 5.5f, 0f)))
            .addComponent(RigidBody3D(10f)).addComponent(BoxCollider3D(Vector3f(0.5f)))
            .addComponent(DestructibleComponent(DestructionMode.REMOVE, 50f, 20f, 1f, surface = "glass"))
        private val logger = LoggerService()
        private val physics3D = PhysicsBackends.create(backend)
        private val host = language.host()
        private val manager = SystemManager()

        init {
            val floor = GameObject("Floor").addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
                .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(10f, 0.5f, 10f)))
            val watcher = GameObject("Watcher").addComponent(Transform()).addComponent(ScriptComponent(language.path))
            listOf(floor, crate, watcher).forEach(scene::addChild)
            val scripting = ScriptingSystem(
                logger, events,
                compileExecutor = Executor(Runnable::run),
                readBytes = { if (it == language.path) language.source.toByteArray() else null },
                hosts = ScriptHostRegistry().apply { register(host) },
            )
            listOf(
                TransformSystem(), PhysicsSystem(mockk(relaxed = true), events, physics3D), HealthSystem(events),
                DestructionSystem(events), scripting,
            ).forEach(manager::addSystem)
        }

        fun start() {
            manager.loadScene(scene)
            manager.start()
            scene.start()
        }

        fun run(frames: Int) = repeat(frames) { manager.update(1f / 60f) }

        fun said() = logger.logs.map { it.message.substringAfter("] ") }
            .filter { " by " in it || it.startsWith("broken") }

        override fun close() {
            host.close()
            physics3D.destroy()
        }
    }

    @ParameterizedTest
    @CsvSource(
        "KOTLIN, BULLET", "KOTLIN, JOLT", "LUA, BULLET", "LUA, JOLT", "TYPESCRIPT, BULLET", "TYPESCRIPT, JOLT",
    )
    fun ACrateThatFallsOnTheFloor_IsHeardBreakingOnce(language: Language, backend: PhysicsBackend) {
        World(language, backend).use { world ->
            world.start()
            world.run(120)
            assertEquals(listOf("broken false", "Crate by Floor true true glass", "broken true"), world.said())
        }
    }

    @ParameterizedTest
    @EnumSource
    fun AShotCrate_NamesTheShooter_WithOrWithoutHealth(language: Language) {
        for (health in listOf(false, true)) {
            World(language, PhysicsBackend.BULLET).use { world ->
                if (health) world.crate.addComponent(HealthComponent(current = 30f, max = 30f))
                val shooter = GameObject("Shooter").addComponent(Transform()).also(world.scene::addChild)
                world.start()
                world.run(2)
                world.events.publish(HitEvent(shooter, world.crate, 60f, "bullet", Vector3f(0f, 5f, 0f)))
                world.run(5)
                val expected = listOf("broken false", "Crate by Shooter false false glass", "broken true")
                assertEquals(expected, world.said(), "health: $health")
            }
        }
    }

    @Test
    fun DebrisThatBreaksFurther_IsNotReported() {
        val piece = GameObject("Piece").addComponent(DestructibleComponent(fractureDepth = 1))
        val event = Fractured(piece, Vector3f(), 0f, "wood", DestructionMode.REMOVE, pieces = 0)
        assertNull(PhysicsEventBindings.scriptEventOf(event, NoFacadeEnv))
    }
}
