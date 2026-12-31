package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.ScriptedActions
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.requireComponent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import java.io.File
import kotlin.io.path.createTempDirectory

class ParkourCourse(backend: PhysicsBackend = PhysicsBackend.BULLET) : AutoCloseable {
    private val dir = createTempDirectory("skate-parkour-course").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    lateinit var engine: Engine
        private set

    var prepare: (Scene) -> Unit = {}

    val serializer get() = session.engine.serializer

    val strings: File get() = dir.walkTopDown().first { it.name == ProjectLayout.STRINGS_FILE }

    class Frame(val feet: Vector3f, val state: TraversalState, val hands: List<Vector3f>)

    init {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "ParkourCourse")
            put("folder", dir.path)
            put("template", ParkourTemplate.ID)
            put("copyEngineDefaults", false)
            put("physicsBackend", backend.name)
        })
        assertTrue(created is OpResult.Ok, "$created")
    }

    override fun close() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private fun handsOf(runner: GameObject): List<Vector3f> {
        val pose = runner.requireComponent<SkeletonComponent>().pose
        val world = runner.requireComponent<Transform>().worldMatrix
        return listOf(HumanoidBone.LEFT_HAND, HumanoidBone.RIGHT_HAND).map { bone ->
            val index = pose.skeleton.getAllBones().first { HumanoidBone.fromName(it.name) == bone }.index
            world.transformPosition(pose.globalTransforms[index].getTranslation(Vector3f()))
        }
    }

    fun play(
        from: Vector3f, frames: Int, input: List<String>, each: (Frame, ScriptedActions) -> Unit = { _, _ -> },
    ): List<Frame> {
        val serializer = session.engine.serializer
        val source = session.scene(ParkourTemplate.SCENE_NAME)
        val scene = ScenePlaySnapshot.capture(source, serializer).decode(serializer)
        val placed = requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER))
        placed.requireComponent<Transform>().translation.set(from)
        prepare(scene)
        val timeline = InputTimeline.parse(input.joinToString("\n"))
        val host = session.playEngine()
        engine = host.engine
        val seen = ArrayList<Frame>()
        val played = host.play(scene.name, ScenePlaySnapshot.capture(scene, serializer)) { world ->
            ScenePlayer(1f / 60f, timeline).play(world, frames) { frame ->
                val runner = host.engine.sceneManager.currentScene?.findFirstByName(ParkourTemplate.RUNNER)
                if (frame > 1 && runner != null) {
                    val feet = runner.requireComponent<Transform>().worldMatrix.getTranslation(Vector3f())
                    val now = Frame(feet, runner.requireComponent<TraversalComponent>().state, handsOf(runner))
                    seen += now
                    each(now, requireNotNull(host.engine.systemManager.getSystem<InputSystem>()).scripted)
                }
            }
        }
        assertEquals(emptyList<Any>(), played.scriptErrors)
        assertEquals(emptyList<String>(), played.run.unknownActions)
        return seen
    }
}
