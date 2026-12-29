package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.ScriptedActions
import com.pafoid.skate.engine.requireComponent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kotlin.io.path.createTempDirectory
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParkourTouchingWallTest {
    private val dir = createTempDirectory("skate-parkour-touch").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    private class Frame(val feet: Vector3f, val state: TraversalState, val hands: List<Vector3f>)

    @BeforeAll
    fun create() {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "ParkourTouch")
            put("folder", dir.path)
            put("template", ParkourTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
    }

    @AfterAll
    fun cleanup() {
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

    private class PatientPlayer {
        private val last = Vector3f()
        private var stuckFor = 0
        val jumps = ArrayList<Int>()

        fun press(frame: Frame, input: ScriptedActions) {
            val feet = frame.feet
            stuckFor = if (hypot(feet.x - last.x, feet.z - last.z) < 0.005f) stuckFor + 1 else 0
            last.set(feet)
            val underRoof = feet.z < ParkourTemplate.DROP_Z - 2f && feet.z > ParkourTemplate.SHIMMY_WALL_Z
            val lane = if (underRoof) ParkourTemplate.HALF_WIDTH - 0.6f else 0f
            val aside = lane - feet.x
            val hanging = frame.state == TraversalState.HANG || frame.state == TraversalState.SHIMMY
            val steers = hanging || (frame.state == TraversalState.NONE && !underRoof)
            val sideways = steers && abs(aside) > 0.15f
            input.set(CharacterActions.SPRINT, 1f)
            input.set(CharacterActions.MOVE_Y, if (sideways) 0f else 1f)
            input.set(CharacterActions.MOVE_X, if (sideways) sign(aside) else 0f)
            val jump = frame.state == TraversalState.NONE && stuckFor >= 30
            val rises = feet.y < UNDER_WATER
            input.set(CharacterActions.JUMP, if (jump || rises) 1f else 0f)
            if (jump) {
                jumps += feet.z.toInt()
                stuckFor = 0
            }
        }
    }

    private fun play(
        from: Vector3f, frames: Int, input: List<String>, each: (Frame, ScriptedActions) -> Unit = { _, _ -> },
    ): List<Frame> {
        val serializer = session.engine.serializer
        val source = session.scene(ParkourTemplate.SCENE_NAME)
        val scene = ScenePlaySnapshot.capture(source, serializer).decode(serializer)
        val placed = requireNotNull(scene.findFirstByName(ParkourTemplate.RUNNER))
        placed.requireComponent<Transform>().translation.set(from)
        val timeline = InputTimeline.parse(input.joinToString("\n"))
        val host = session.playEngine()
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
        return seen
    }

    private fun forward(from: Int, to: Int) = """
        {"frame": $from, "action": "moveY", "value": 1}
        {"frame": $to, "action": "moveY", "value": 0}
    """.trimIndent()

    private fun jump(at: Int) = """{"frame": $at, "action": "jump", "tap": true}"""

    private fun assertPressed(frame: Frame, faceZ: Float) =
        assertEquals(ParkourTemplate.RUNNER_RADIUS, frame.feet.z - faceZ, 0.03f, "pressed against the wall")

    @Test
    fun JumpAgainstTheWall_GrabsTheLedge_WithBothHandsWhereAGrabFromAStepAwayPutsThem() {
        val face = ParkourTemplate.LEDGE_Z
        val pressed = play(Vector3f(0f, 0.05f, face + 1.5f), 300, listOf(forward(0, PRESS - 20), jump(PRESS)))
        assertPressed(pressed[PRESS - 5], face)
        val away = play(Vector3f(0f, 0.05f, face + 0.4f), 300, listOf(jump(PRESS)))
        listOf(pressed, away).forEach { assertEquals(TraversalState.HANG, it.last().state, "${it.last().feet}") }
        pressed.last().hands.zip(away.last().hands).forEach { (hand, expected) ->
            assertEquals(0f, hand.distance(expected), 0.02f, "$hand, from a step away $expected")
            assertEquals(ParkourTemplate.WALL_HEIGHT, hand.y, 0.15f, "at the edge's height")
            assertEquals(face, hand.z, 0.15f, "at the edge")
        }
    }

    @Test
    fun TheCourse_IsRunToPastThePool_ByAPlayerWhoPressesJumpOnlyOnceStuckAtAWall() {
        val player = PatientPlayer()
        val frames = play(ParkourTemplate.START, 120 * 60, emptyList(), player::press)
        val passed = frames.indexOfFirst { it.feet.z < ParkourTemplate.POOL_FAR_Z - 1f && it.feet.y > -0.05f }
        assertTrue(passed > 0, "stuck at ${frames.last().feet} ${frames.last().state}, jumps ${player.jumps}")
    }

    @Test
    fun JumpAtThePoolEdge_ClimbsOut_WhileTouchingIt() {
        val edge = ParkourTemplate.POOL_FAR_Z
        val start = Vector3f(0f, -1.5f, edge + 2f)
        listOf(300, 340, 397).forEach { press ->
            val frames = play(start, press + 120, listOf(forward(0, press + 60), jump(press)))
            assertPressed(frames[press - 5], edge)
            assertTrue(frames[press - 5].feet.y < -1f, "swimming: ${frames[press - 5].feet}")
            assertTrue(frames.any { it.state == TraversalState.CLIMB_UP }, "climbs at $press")
            assertTrue(frames.last().feet.let { it.y > -0.05f && it.z < edge }, "on the deck: ${frames.last().feet}")
        }
    }

    private companion object {
        const val PRESS = 150
        const val UNDER_WATER = -2f
    }
}
