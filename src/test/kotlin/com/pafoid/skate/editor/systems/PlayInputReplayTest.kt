package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.QueryOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.input.TimelineAt
import com.pafoid.skate.engine.input.TimelineEvent
import com.pafoid.skate.engine.input.TimelineInput
import com.pafoid.skate.templates.EmptyTemplate
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.math.abs

/**
 * Acceptance, headless: a 10 s Play take recorded by [PlayInputRecorder] at one frame rate replays through
 * the input timeline (`scene.run --input`, the same `t`-keyed timeline `project.play --input` reads) at another
 * frame rate to the same tracked end position, within the drift of real-time frame steps.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PlayInputReplayTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-play-input").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun PlayInputTake_ReplaysThroughTheInputTimelineToTheSameTrackedEndPosition() {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "Recorder")
            put("folder", dir.path)
            put("template", EmptyTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
        val projectDir = File(session.project.projectPath).parentFile
        val script = "Assets/Scripts/Mover.lua"
        File(projectDir, script).apply { parentFile.mkdirs() }.writeText(
            "function onUpdate(ctx, dt)\n" +
                "  local t = ctx.entity.transform\n" +
                "  t.position.x = t.position.x + ctx.input.action('moveX') * $SPEED * dt\n" +
                "  t.position.z = t.position.z + ctx.input.action('jump') * $SPEED * dt\n" +
                "end\n",
        )
        val scene = session.scenes.single()
        scene.addChild(GameObject("Mover").addComponent(Transform()).addComponent(ScriptComponent(script)))

        // The "player": steers left and right and holds jump now and then over 10 s, recorded at 50 fps.
        val player = InputTimeline(
            listOf(
                TimelineEvent(TimelineAt.Seconds(0.5f), "moveX", TimelineInput.Value(1f)),
                TimelineEvent(TimelineAt.Seconds(2.2f), "jump", TimelineInput.Press(true)),
                TimelineEvent(TimelineAt.Seconds(3.0f), "moveX", TimelineInput.Value(-0.5f)),
                TimelineEvent(TimelineAt.Seconds(4.1f), "jump", TimelineInput.Press(false)),
                TimelineEvent(TimelineAt.Seconds(6.0f), "moveX", TimelineInput.Value(0.75f)),
                TimelineEvent(TimelineAt.Seconds(8.3f), "moveX", TimelineInput.Value(0f)),
                TimelineEvent(TimelineAt.Seconds(9.0f), "jump", TimelineInput.Tap),
            ),
        )
        val play = session.playEngine()
        val recorder = PlayInputRecorder({ play.engine.systemManager }, { play.engine.runtimePlaying })
        assertTrue(recorder.start(scene.name))
        val snapshot = ScenePlaySnapshot.capture(scene, session.engine.serializer)
        val recorded = play.play(scene.name, snapshot, ScenePlayer(1f / 50f, player), frames = 500)
        assertTrue(recorded.scriptErrors.isEmpty(), "${recorded.scriptErrors}")
        val mover = recorded.copy.children.single { it.name == "Mover" }
        val recordedEnd = mover.getComponent<Transform>()!!.worldMatrix.getTranslation(Vector3f())
        val take = recorder.stop(projectDir)!!
        assertTrue(take.path.replace('\\', '/').contains("/Captures/input/${scene.name}-"), take.path)
        assertTrue(abs(recordedEnd.x) > 1f && abs(recordedEnd.z) > 1f, "the take moved the mover: $recordedEnd")

        val replay = QueryOps.sceneRun.invoke(session, buildJsonObject {
            put("frames", 600)
            put("dt", 1.0 / 60.0)
            put("input", take.path)
            put("track", "Mover")
        })
        assertTrue(replay is OpResult.Ok, "$replay")
        val tracked = (replay as OpResult.Ok).data.jsonObject["tracked"]!!.jsonObject
        val end = tracked["Mover"]!!.jsonArray.map { it.jsonPrimitive.float }
        // Each of the take's value changes lands up to one replay frame late: at most SPEED / 60 per change.
        val tolerance = SPEED / 60f * player.events.size
        assertEquals(recordedEnd.x, end[0], tolerance, "x after the replay")
        assertEquals(recordedEnd.z, end[2], tolerance, "z after the replay")
    }

    private companion object {
        const val SPEED = 4f
    }
}
