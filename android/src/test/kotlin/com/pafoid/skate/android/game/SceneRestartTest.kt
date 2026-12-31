package com.pafoid.skate.android.game

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.ProjectRuntime
import org.joml.Vector3f
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class SceneRestartTest {
    private val engine = Engine()
    private val scenes = engine.sceneManager

    @After
    fun tearDown() = ProjectRuntime(engine).reset()

    @Test
    fun restart_afterASceneSwitch_restoresTheCurrentSceneEveryTime() {
        scenes.openScene(scene("Menu", x = 1f))
        val restart = SceneRestart(engine)
        scenes.openScene(scene("Level", x = 2f), forceSingle = true)

        repeat(2) {
            play()
            restart.restart()

            assertEquals(listOf("Level"), scenes.openScenes.map { it.name })
            assertEquals(listOf("Box"), current().children.map { it.name })
            assertEquals(2f, box().translation.x, 0f)
        }
    }

    @Test
    fun restart_backInASceneThatStayedOpen_restoresItsFirstState() {
        val menu = scene("Menu", x = 1f)
        scenes.openScene(menu)
        val restart = SceneRestart(engine)
        play()
        scenes.openScene(scene("Level", x = 2f))
        scenes.switchScene(menu)

        restart.restart()

        assertEquals("Menu", current().name)
        assertEquals(1f, box().translation.x, 0f)
        assertEquals(listOf("Menu", "Level"), scenes.openScenes.map { it.name })
    }

    private fun scene(name: String, x: Float) = Scene(name).apply {
        addChild(GameObject("Box").addComponent(Transform(Vector3f(x, 0f, 0f))))
    }

    private fun play() {
        box().translation.set(9f, 9f, 9f)
        current().addChild(GameObject("Spawned"))
    }

    private fun current(): Scene = checkNotNull(scenes.currentScene)

    private fun box(): Transform = checkNotNull(current().children.first { it.name == "Box" }.getComponent<Transform>())
}
