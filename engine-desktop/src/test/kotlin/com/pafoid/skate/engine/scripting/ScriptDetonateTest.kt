package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.ProjectileComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.systems.CombatSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.ProjectileSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.ecs.systems.WeaponSystem
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.gameplay.weapons.ProjectileContact
import com.pafoid.skate.engine.gameplay.weapons.ProjectileDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.util.concurrent.Executor
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ScriptDetonateTest {
    enum class Charge(val path: String, val source: String, val host: () -> ScriptHost) {
        KOTLIN(
            "c4.kts",
            """
            var frame = 0
            onUpdate { ctx, _ ->
                frame++
                if (frame == $THROW) ctx.weapons.fire()
                if (frame == $DETONATE) ctx.weapons.detonate()
            }
            """.trimIndent(),
            ::KotlinScriptHost,
        ),
        LUA(
            "c4.lua",
            """
            local frame = 0
            function onUpdate(ctx, dt)
              frame = frame + 1
              if frame == $THROW then ctx.weapons.fire() end
              if frame == $DETONATE then ctx.weapons.detonate() end
            end
            """.trimIndent(),
            ::LuaScriptHost,
        ),
        TYPESCRIPT(
            "c4.ts",
            """
            let frame = 0;
            export function onUpdate(ctx: any, dt: number) {
              frame++;
              if (frame === $THROW) ctx.weapons.fire();
              if (frame === $DETONATE) ctx.weapons.detonate();
            }
            """.trimIndent(),
            ::TypeScriptHost,
        ),
    }

    @ParameterizedTest
    @EnumSource
    fun Detonate_SetsOffThePlantedC4(charge: Charge) {
        val events = EventSystem()
        val logger = LoggerService()
        val blasts = ArrayList<Exploded>().also { list -> events.subscribe<Exploded> { list += it } }
        val scene = Scene("Level1")
        scene.addChild(
            GameObject("Wall").addComponent(Transform(Vector3f(0f, 2f, 3f)))
                .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(2f, 2f, 0.1f))),
        )
        scene.addChild(
            GameObject("Player").addComponent(Transform()).addComponent(CharacterBody3D())
                .addComponent(WeaponHolderComponent(mutableListOf("c4"))).addComponent(ScriptComponent(charge.path)),
        )
        val library = WeaponLibrary { error(it) }.apply { define(WeaponSet(listOf(C4))) }
        val world = PhysicsBackends.create(PhysicsBackend.BULLET)
        val physics = PhysicsSystem(mockk(relaxed = true), events, world)
        val combat = CombatSystem(events) { physics.queries }
        val host = charge.host()
        val scripting = ScriptingSystem(
            logger, events,
            services = ScriptServices(weapons = library),
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == charge.path) charge.source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )
        val manager = SystemManager()
        listOf(
            TransformSystem(), physics, combat, scripting,
            WeaponSystem(events, { physics.queries }, library, combat),
            ProjectileSystem(events) { physics.queries },
        ).forEach(manager::addSystem)
        fun charges() = scene.children.count { it.getComponent<ProjectileComponent>() != null && !it.isDead }
        try {
            manager.loadScene(scene)
            manager.start()
            scene.start()

            repeat(DETONATE - 1) { manager.update(1f / 60f) }
            assertEquals(1, charges(), logger.logs.joinToString { it.message })
            assertTrue(blasts.isEmpty(), "it waits for its trigger")

            repeat(3) { manager.update(1f / 60f) }
            assertEquals(1, blasts.size, logger.logs.joinToString { it.message })
            assertEquals(0, charges())
        } finally {
            host.close()
            world.destroy()
        }
    }

    private companion object {
        const val THROW = 3
        const val DETONATE = 90

        val C4 = WeaponDefinition(
            "c4", kind = WeaponKind.PROJECTILE, drawSeconds = 0f,
            projectile = ProjectileDefinition(
                contact = ProjectileContact.STICK, remote = true, splashRadius = 5f, speed = 12f,
            ),
        )
    }
}
