package com.pafoid.skate.templates.showcase

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.input.listeners.KeyListener
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UITextInputComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kotlin.io.path.createTempDirectory

private const val LOBBY = "showcase.online.phase.lobby"
private const val COUNTDOWN = "showcase.online.phase.countdown"
private const val KEY_FRAMES = 4

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FeatureShowcaseTypingTest {
    private val dir = createTempDirectory("skate-showcase-typing").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @BeforeAll
    fun create() {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "ShowcaseTyping")
            put("folder", dir.path)
            put("template", FeatureShowcaseTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private class Game(val scene: Scene, val keys: KeyListener) {
        val camera: Transform = scene.getAllChildren()
            .first { it.getComponent<FreeFlyCameraComponent>() != null }.requireComponent()
        val phase: String get() = named(FeatureShowcase.ONLINE_PHASE).requireComponent<UITextComponent>().key
        val name: String get() = named(FeatureShowcase.ONLINE_NAME).requireComponent<UITextInputComponent>().text

        fun named(name: String): GameObject = scene.getAllChildren().first { it.name == name }

        fun openPanel() {
            named(FeatureShowcase.ONLINE_CANVAS).requireComponent<UICanvasComponent>().visible = true
        }

        fun focus(name: String) = named(name).requireComponent<UIElementComponent>().requestFocus()

        fun press(key: Char) {
            keys.keyCallback(0L, key.code, 0, KeyAction.PRESS, 0)
            keys.charCallback(0L, key.code)
        }

        fun release(key: Char) = keys.keyCallback(0L, key.code, 0, KeyAction.RELEASE, 0)
    }

    private fun play(script: suspend SequenceScope<Unit>.(Game) -> Unit) {
        val serializer = session.engine.serializer
        val snapshot = ScenePlaySnapshot.capture(session.scene(FeatureShowcaseTemplate.SCENE_NAME), serializer)
        val host = session.playEngine()
        var finished = false
        host.play(FeatureShowcaseTemplate.SCENE_NAME, snapshot) { world ->
            var steps: Iterator<Unit>? = null
            ScenePlayer(1f / 60f).play(world, frames = 200) { frame ->
                if (frame == 0) return@play
                val running = steps ?: sequence {
                    val scene = requireNotNull(host.engine.sceneManager.currentScene)
                    script(Game(scene, host.engine.inputProvider.keyListener))
                }.iterator().also { steps = it }
                if (running.hasNext()) running.next() else finished = true
            }
        }
        assertTrue(finished, "the script ran to its end")
    }

    private suspend fun SequenceScope<Unit>.frames(count: Int) = repeat(count) { yield(Unit) }

    private suspend fun SequenceScope<Unit>.type(game: Game, text: String) = text.forEach { key ->
        game.press(key)
        frames(KEY_FRAMES)
        game.release(key)
        frames(1)
    }

    @Test
    fun TypingInTheNameField_PressesNoGameKey_AndTheKeysWorkAgainAfterTheFocusLeaves() = play { game ->
        game.openPanel()
        frames(2)
        game.focus(FeatureShowcase.ONLINE_NAME)
        frames(2)
        val start = Vector3f(game.camera.translation)

        type(game, "OWASD")
        assertEquals("OWASD", game.name)
        assertEquals(LOBBY, game.phase, "O starts no race")
        assertEquals(start, game.camera.translation, "W A S D leave the camera alone")

        game.press('W')
        frames(KEY_FRAMES)
        game.focus(FeatureShowcase.ONLINE_HOST)
        frames(KEY_FRAMES)
        assertEquals(start, game.camera.translation, "a key still held from typing does not act")
        game.release('W')
        frames(1)

        type(game, "W")
        assertNotEquals(start, game.camera.translation, "W flies again")
        type(game, "O")
        assertEquals(COUNTDOWN, game.phase, "O starts the race again")
        assertEquals("OWASDW", game.name, "nothing more reached the field")
    }
}
