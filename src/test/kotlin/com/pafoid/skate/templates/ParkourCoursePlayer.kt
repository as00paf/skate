package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.ScriptedActions
import com.pafoid.skate.engine.requireComponent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import kotlin.io.path.createTempDirectory

internal class ParkourCoursePlayer : AutoCloseable {
    private val dir = createTempDirectory("skate-parkour-course").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    init {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "ParkourCourse")
            put("folder", dir.path)
            put("template", ParkourTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
    }

    override fun close() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    fun play(from: Vector3f, frames: Int, input: List<String>, each: (GameObject, ScriptedActions) -> Unit) {
        val serializer = session.engine.serializer
        val source = session.scene(ParkourTemplate.SCENE_NAME)
        val scene = ScenePlaySnapshot.capture(source, serializer).decode(serializer)
        val placed = requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER))
        placed.requireComponent<Transform>().translation.set(from)
        val timeline = InputTimeline.parse(input.joinToString("\n"))
        val host = session.playEngine()
        val played = host.play(scene.name, ScenePlaySnapshot.capture(scene, serializer)) { world ->
            ScenePlayer(1f / 60f, timeline).play(world, frames) { frame ->
                val runner = host.engine.sceneManager.currentScene?.findFirstByName(ParkourTemplate.RUNNER)
                if (frame > 1 && runner != null) {
                    each(runner, requireNotNull(host.engine.systemManager.getSystem<InputSystem>()).scripted)
                }
            }
        }
        assertEquals(emptyList<Any>(), played.scriptErrors)
    }

    companion object {
        fun forward(from: Int, to: Int) = """
            {"frame": $from, "action": "moveY", "value": 1}
            {"frame": $to, "action": "moveY", "value": 0}
        """.trimIndent()

        fun jump(at: Int) = """{"frame": $at, "action": "jump", "tap": true}"""
    }
}
