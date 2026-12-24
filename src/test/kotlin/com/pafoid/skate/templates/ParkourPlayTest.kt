package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.QueryOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParkourPlayTest {
    private val dir = createTempDirectory("skate-parkour-play").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    private val jumpTimeline = File("docs/testing/EDT-206-jump.jsonl").readText()

    private val jumpByFrame = File("docs/testing/GPL-99-jump.jsonl").readText()

    @BeforeAll
    fun create() {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "ParkourPlay")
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

    private fun play(seconds: Float, input: String? = null): Pair<Vector3f, Vector3f> {
        val result = QueryOps.sceneRun.invoke(session, buildJsonObject {
            put("scene", ParkourTemplate.SCENE_NAME)
            put("frames", Math.round(seconds * 60f))
            put("dt", 1.0 / 60.0)
            put("track", "${ParkourTemplate.RUNNER}, ${ParkourTemplate.CAMERA}")
            input?.let { put("input", it) }
        })
        assertTrue(result is OpResult.Ok, "$result")
        val tracked = (result as OpResult.Ok).data.jsonObject["tracked"].orFail().jsonObject
        fun at(name: String): Vector3f {
            val xyz = tracked[name].orFail().jsonArray.map { it.jsonPrimitive.float }
            return Vector3f(xyz[0], xyz[1], xyz[2])
        }
        return at(ParkourTemplate.RUNNER) to at(ParkourTemplate.CAMERA)
    }

    @Test
    fun JumpTimeline_LiftsTheRunnerOffTheGround() {
        val (still, _) = play(1.3f)
        val (jumping, _) = play(1.3f, jumpTimeline)
        assertTrue(still.y < 0.2f, "the runner stands on the floor without input: $still")
        assertTrue(jumping.y > still.y + 0.3f, "the jump lifted the runner: $jumping, without the jump $still")
        val (byFrame, _) = play(1.3f, jumpByFrame)
        assertTrue(byFrame.y > still.y + 0.3f, "the frame timeline lifted the runner: $byFrame")
    }

    @Test
    fun FollowCamera_StaysBehindTheRunner_NotAgainstItsBack() {
        for (input in listOf(null, jumpTimeline)) {
            val (runner, camera) = play(1.3f, input)
            val pivot = Vector3f(runner).add(0f, 1.4f, 0f)
            val distance = camera.distance(pivot)
            val jumping = input != null
            assertTrue(distance > 3.5f, "camera $camera is $distance m from the pivot $pivot (jumping: $jumping)")
            assertTrue(camera.z > runner.z + 3f, "camera behind the runner (course along -Z): $camera, $runner")
        }
    }
}
