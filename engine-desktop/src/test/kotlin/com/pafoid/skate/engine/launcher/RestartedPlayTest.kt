package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavAgentMode
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.navigation.NavAgentStatus
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.host.ScriptFactory
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.host.ScriptLoadResult
import com.pafoid.skate.engine.scripting.host.ScriptSource
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.util.concurrent.Executor
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RestartedPlayTest {
    private val compiles = ArrayDeque<Runnable>()

    private object Host : ScriptHost {
        override val language = ScriptLanguage.LUA
        override val fileExtensions = setOf("fake")

        override fun load(source: ScriptSource) = ScriptLoadResult.Success(object : ScriptFactory {
            override fun instantiate() = object : Script {}
        })
    }

    private val engine = Engine(referenceOnlyAssets = true).apply {
        logger.consoleSink = { _, _ -> }
        startHeadless()
        systemManager.getSystem<ScriptingSystem>()?.let(systemManager::removeSystem)
        systemManager.addSystem(
            ScriptingSystem(
                logger, eventSystem,
                compileExecutor = Executor { compiles.addLast(it) },
                readBytes = { "source".toByteArray() },
                hosts = ScriptHostRegistry().apply { register(Host) },
            ),
        )
    }

    @AfterEach
    fun close() = engine.destroy()

    private fun arena(name: String) = Scene(name).apply {
        addChild(
            GameObject("Floor").addComponent(Transform(Vector3f(0f, -0.5f, 0f)))
                .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(10f, 0.5f, 10f))),
        )
        addChild(
            GameObject("Navigation").addComponent(Transform())
                .addComponent(NavigationComponent(size = Vector3f(18f, 6f, 18f))),
        )
        addChild(
            GameObject("Player").addComponent(Transform(Vector3f(0f, 0f, 6f))).addComponent(HealthComponent())
                .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(0.3f, 1.8f, 0.3f))),
        )
        addChild(
            GameObject("Enemy").addComponent(Transform(Vector3f(0f, 0f, -6f)))
                .addComponent(
                    NavAgentComponent(NavAgentMode.KINEMATIC, targetName = "Player", stoppingDistance = 1.5f),
                ),
        )
        addChild(GameObject("Rules").addComponent(Transform()).addComponent(ScriptComponent("rules.fake")))
    }

    private val scene: Scene get() = checkNotNull(engine.sceneManager.currentScene) { "no scene" }

    private fun named(name: String): GameObject = checkNotNull(scene.findFirstByName(name)) { "no $name" }

    private fun step(times: Int) = repeat(times) { engine.stepSimulation(1f / 60f) }

    private fun compileAll() {
        while (compiles.isNotEmpty()) compiles.removeFirst().run()
    }

    private fun loadAndPlay() {
        step(3)
        assertTrue(engine.isHeldForLoading, "held until its scripts have compiled")
        compileAll()
        step(60)
        assertFalse(engine.paused)
    }

    private fun assertEnemyComes(message: String) {
        val enemy = named("Enemy")
        assertEquals(NavAgentStatus.MOVING, enemy.requireComponent<NavAgentComponent>().status, message)
        assertTrue(enemy.requireComponent<Transform>().translation.z > -5f, message)
    }

    private fun play() {
        engine.sceneManager.openScene(arena("Arena"))
        engine.runtimePlaying = true
        loadAndPlay()
        assertEnemyComes("the first game")
    }

    @Test
    fun Restart_WhileScriptsCompile_EnemiesFindTheirPathAgain() {
        val restart = GameSceneRestart(engine.sceneManager, engine.serializer, engine.eventSystem)
        play()
        repeat(2) {
            restart.restart()
            loadAndPlay()
            assertEnemyComes("restart ${it + 1}")
        }
    }

    @Test
    fun SceneSwitch_WhileScriptsCompile_EnemiesFindTheirPath() {
        play()
        engine.sceneManager.openScene(arena("Level 2"), forceSingle = true)
        loadAndPlay()
        assertEnemyComes("the next scene")
    }

    @Test
    fun Restart_DropsAnAttackStillWaitingFromTheOldGame() {
        val restart = GameSceneRestart(engine.sceneManager, engine.serializer, engine.eventSystem)
        play()
        engine.eventSystem.publish(
            AttackRequest(
                null, AttackKind.RANGED, Vector3f(0f, 1f, 0f), Vector3f(0f, 0f, 1f), damage = 40f, range = 20f,
            ),
        )
        restart.restart()
        loadAndPlay()
        val health = named("Player").requireComponent<HealthComponent>()
        assertEquals(health.max, health.current, "the restarted player starts unhurt")
    }
}
