package com.pafoid.skate.templates

import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.AiSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterMotionSystem
import com.pafoid.skate.engine.ecs.systems.CombatSystem
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.HealthSystem
import com.pafoid.skate.engine.ecs.systems.LocomotionSystem
import com.pafoid.skate.engine.ecs.systems.NavAgentSystem
import com.pafoid.skate.engine.ecs.systems.NavigationSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.ecs.systems.WeaponSystem
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.SceneScriptNavigation
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.testing.orFail
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.Executor
import kotlin.math.abs

class FpsArenaTemplateTest {
    private fun playerOf(scene: Scene): GameObject = scene.children.single { it.name == FpsArenaTemplate.PLAYER }

    private val dt = 1f / 60f
    private var world: IPhysics3D? = null

    @AfterEach
    fun tearDown() {
        world?.destroy()
    }

    private fun prefabs(): PrefabsGenerator {
        val assets = pathEchoAssets()
        return prefabsOver(assets)
    }

    private val script: String =
        FpsArenaTemplate::class.java.getResource(FpsArenaTemplate.SCRIPT_RESOURCE).orFail().readText()

    private fun named(scene: Scene, name: String): GameObject = scene.findFirstByName(name) ?: error("no $name")

    private fun enemies(scene: Scene, wave: Int): List<GameObject> =
        FpsArenaTemplate.WAVES[wave - 1].indices.map { named(scene, FpsArenaTemplate.enemyName(wave, it)) }

    private fun inArena(p: Vector3f) = abs(p.x) < FpsArenaTemplate.HALF && abs(p.z) < FpsArenaTemplate.HALF && p.y > -1f

    @Test
    fun `the script's waves and spawns are the template's`() {
        assertTrue(script.contains("val WAVE_SIZES = listOf(${FpsArenaTemplate.WAVES.joinToString { "${it.size}" }})"), "wave sizes")
        val spawns = Regex("""Vector3f\((-?[\d.]+)f, (-?[\d.]+)f, (-?[\d.]+)f\)""")
            .findAll(script.substringAfter("val SPAWNS = listOf(").substringBefore("\n)"))
            .map { m -> Vector3f(m.groupValues[1].toFloat(), m.groupValues[2].toFloat(), m.groupValues[3].toFloat()) }.toList()
        assertEquals(FpsArenaTemplate.SPAWNS, spawns)
        assertTrue(script.contains("\"${FpsArenaTemplate.PLAYER}\""))
        assertTrue(script.contains("\"Enemy_\${w}_\$i\""), "the enemies' names")
        assertEquals(FpsArenaTemplate.enemyName(2, 3), "Enemy_2_3")
    }

    private inner class Play {
        val pressed = HashSet<String>()
        var restarts = 0
        val events = EventSystem()
        val logger = LoggerService()
        val errors = ArrayList<ScriptErrorEvent>()
        val scene = FpsArenaTemplate.arena(prefabs(), scripted = true)
        val physics = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(PhysicsBackend.BULLET).also { world = it })
        val navigation = NavigationSystem { physics.queries }
        val combat = CombatSystem(events) { physics.queries }
        val library = WeaponLibrary().also { it.define(WeaponSamples.weaponSet()) }
        val player = playerOf(scene)
        val health = player.requireComponent<HealthComponent>()

        init {
            events.subscribe<ScriptErrorEvent> { errors += it }
            val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
            SystemManager().apply {
                addSystem(TransformSystem())
                addSystem(physics)
                addSystem(PhysicsFrameSystem(physics))
                addSystem(GroundProbeSystem(physics.groundQueries))
                addSystem(combat)
                addSystem(WeaponSystem(events, { physics.queries }, library, combat))
                addSystem(HealthSystem(events))
                addSystem(navigation)
                addSystem(AiSystem(events, navigation, combat, { physics.queries }))
                addSystem(NavAgentSystem(navigation))
                addSystem(LocomotionSystem(cameras, null, events))
                addSystem(CharacterMotionSystem())
                addSystem(ScriptingSystem(
                    logger, events,
                    services = ScriptServices(
                        input = object : ScriptInput {
                            override fun isKeyDown(key: Int) = false
                            override fun isKeyPressed(key: Int) = false
                            override fun isKeyReleased(key: Int) = false
                            override fun isMouseButtonDown(button: Int) = false
                            override fun action(name: String) = if (name in pressed) 1f else 0f
                            override fun isActionDown(name: String) = name in pressed
                            override fun wasActionPressed(name: String) = name in pressed
                        },
                        teleport = physics::teleport, navigation = SceneScriptNavigation(navigation::navigationAt),
                        restart = { restarts++ },
                    ),
                    compileExecutor = Executor(Runnable::run),
                    readBytes = { scriptBytes(it) },
                    hosts = ScriptHostRegistry().apply { register(KotlinScriptHost()) },
                ))
                start()
                loadScene(scene)
                manager = this
            }
            scene.isRunning = true
        }

        private fun scriptBytes(path: String): ByteArray? = when (path) {
            PATH -> script.toByteArray()
            else -> null
        }

        lateinit var manager: SystemManager

        fun frames(n: Int) = repeat(n) { manager.update(dt) }

        fun seconds(s: Float) = frames((s / dt).toInt())

        fun hud(name: String): UITextComponent = named(scene, name).requireComponent<UITextComponent>()

        fun kill(enemy: GameObject) = events.publish(HitEvent(player, enemy, 10_000f, "physical", Vector3f(), Vector3f()))

        fun position(go: GameObject): Vector3f = CharacterBodies.of(go)?.getWorldPosition() ?: go.requireComponent<Transform>().translation
    }

    @Test
    fun `clearing a wave sends the next one in from the pen, and clearing every wave wins`() {
        val play = Play()
        play.frames(5)
        assertEquals(emptyList<Any>(), play.errors.map { it.error })
        assertEquals("fps.fight", play.hud("HintText").key)
        assertEquals(listOf("1", "3"), play.hud("WaveText").args)
        assertEquals(listOf("3"), play.hud("EnemiesText").args)

        var expectedScore = 0
        for (wave in 1..FpsArenaTemplate.WAVES.size) {
            val group = enemies(play.scene, wave)
            if (wave > 1) {
                play.frames(10)
                assertEquals("fps.incoming", play.hud("HintText").key, "wave $wave announced")
                assertTrue(group.all { play.position(it).y < FpsArenaTemplate.PEN_Y + 2f }, "wave $wave still in the pen")
                play.seconds(4f)
                group.forEachIndexed { i, enemy ->
                    val p = play.position(enemy)
                    assertTrue(inArena(p), "${enemy.name} entered the arena: $p")
                    val spawn = FpsArenaTemplate.SPAWNS[i]
                    assertTrue(abs(p.x - spawn.x) < 3f && abs(p.z - spawn.z) < 3f, "${enemy.name} near $spawn: $p")
                }
                assertEquals(listOf("$wave", "3"), play.hud("WaveText").args)
                assertEquals(listOf("${group.size}"), play.hud("EnemiesText").args)
            } else {
                play.seconds(2.5f)
            }
            group.dropLast(1).forEach(play::kill)
            play.frames(3)
            assertEquals(listOf("1"), play.hud("EnemiesText").args, "wave $wave: one left")
            play.kill(group.last())
            play.frames(3)
            expectedScore += group.size * 100 + 250
            assertEquals(listOf("$expectedScore"), play.hud("ScoreText").args, "after wave $wave")
        }
        val hint = play.hud("HintText")
        assertEquals("fps.won", hint.key)
        assertEquals("$expectedScore", hint.args[1])
        assertEquals(emptyList<Any>(), play.errors.map { it.error })
        play.seconds(6f)
        assertEquals("fps.won", play.hud("HintText").key)
        assertSame(null, play.scene.findFirstByName(FpsArenaTemplate.enemyName(1, 0)))
    }

    @Test
    fun `the HUD shows the player's health, its death loses for good, and fps-restart restarts the arena`() {
        val play = Play()
        play.seconds(2.5f)
        val enemy = enemies(play.scene, 1).first()
        play.events.publish(HitEvent(enemy, play.player, 30f, "physical", Vector3f(), Vector3f()))
        play.frames(3)
        assertEquals(emptyList<Any>(), play.errors.map { it.error })
        assertEquals(listOf("${(play.health.current).toInt()}"), play.hud("HealthText").args)
        assertTrue(play.health.current <= FpsArenaTemplate.PLAYER_HEALTH - 30f)
        assertEquals(0, play.restarts, "no restart unasked")

        play.events.publish(HitEvent(enemy, play.player, 10_000f, "physical", Vector3f(), Vector3f()))
        play.frames(3)
        assertTrue(play.health.dead)
        val hint = play.hud("HintText")
        assertEquals("fps.lost", hint.key)
        assertEquals(listOf("1", "0"), hint.args)
        assertTrue(named(play.scene, "HintText").requireComponent<UIElementComponent>().visible)
        assertEquals(listOf("0"), play.hud("HealthText").args)
        val time = play.hud("TimeText").args
        FpsArenaTemplate.WAVES.indices.forEach { w -> enemies(play.scene, w + 1).forEach(play::kill) }
        play.seconds(1f)
        assertEquals("fps.lost", play.hud("HintText").key)
        assertEquals(time, play.hud("TimeText").args)
        assertEquals(0, play.restarts)

        play.pressed += FpsArenaTemplate.RESTART_ACTION
        play.frames(1)
        assertEquals(1, play.restarts)
        play.pressed.clear()
        play.frames(3)
        assertEquals(1, play.restarts)
        assertEquals(emptyList<Any>(), play.errors.map { it.error })
    }

    private companion object {
        const val PATH = "Assets/Scripts/arena.kts"
    }
}
