package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.QueryOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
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

/**
 * The Parkour scene as a new project from the template has it, played headless with the engine's systems (physics,
 * character, camera): the jump timelines in docs/testing lift the runner, and the follow camera stays its distance
 * behind the runner instead of jamming against its back.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ParkourPlayTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-parkour-play").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    /** Jump pressed at 1.0 s, let go at 1.2 s. */
    private val jumpTimeline = File("docs/testing/EDT-206-jump.jsonl").readText()

    /** The same jump by frame (60 to 75): a long first Play frame cannot squash the press and release together. */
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

    /** Runner and camera world positions after [seconds] of Play at 60 Hz, with [input] or none. */
    private fun play(seconds: Float, input: String? = null): Pair<Vector3f, Vector3f> {
        val result = QueryOps.sceneRun.invoke(session, buildJsonObject {
            put("scene", ParkourTemplate.SCENE_NAME)
            put("frames", Math.round(seconds * 60f))
            put("dt", 1.0 / 60.0)
            put("track", "${ParkourTemplate.RUNNER}, ${ParkourTemplate.CAMERA}")
            input?.let { put("input", it) }
        })
        assertTrue(result is OpResult.Ok, "$result")
        val tracked = (result as OpResult.Ok).data.jsonObject["tracked"]!!.jsonObject
        fun at(name: String): Vector3f {
            val xyz = tracked[name]!!.jsonArray.map { it.jsonPrimitive.float }
            return Vector3f(xyz[0], xyz[1], xyz[2])
        }
        return at(ParkourTemplate.RUNNER) to at(ParkourTemplate.CAMERA)
    }

    @Test
    fun JumpTimeline_LiftsTheRunnerOffTheGround() {
        // 0.3 s after the press: well up the jump, not yet back down.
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

    @Test
    fun CrouchAndSlide_InTheRealScene_CrouchingSlowsTheRun_AndASlideCarriesFurther() {
        val (ran, _) = play(1f, File("docs/testing/GPL-104-run.jsonl").readText())
        val (crouched, _) = play(1f, File("docs/testing/GPL-104-crouch-run.jsonl").readText())
        val (slid, _) = play(1f, File("docs/testing/GPL-104-slide.jsonl").readText())
        assertTrue(-ran.z > 4f, "sprint runs down the course: run $ran, crouched $crouched, slide $slid")
        assertTrue(-crouched.z < -ran.z * 0.75f, "crouched from the start, slower: $crouched, running $ran")
        assertTrue(-slid.z > -crouched.z + 1f, "crouch pressed at a run slides on: $slid, crouched $crouched")
    }
}
