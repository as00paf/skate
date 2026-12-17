package com.pafoid.skate.engine.render.capture

import com.pafoid.skate.editor.operations.CaptureOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.testing.GpuTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.math.abs

/**
 * `scene.capture` on the real render host, three times over the same Feature Showcase views, gives the same
 * pixels (within 1 LSB per channel). The particles view has unseeded emitters (seed 0, which used to draw from
 * `Random.Default`); the nature view has foliage LODs (wall-clock cross-fades) and wind. The particle region must
 * also change between frame 0 and the later shots, so the comparison covers particles that are actually drawn.
 * Images stay in `build/ren114`.
 */
@GpuTest
class DeterministicCaptureGpuTest {
    private val keep = File("build/ren114").apply { mkdirs() }

    private class View(val name: String, val x: Float, val y: Float, val z: Float, val pitch: Float)

    @Test
    fun SameCapture_ThreeTimes_GivesTheSamePixels() {
        val dir = createTempDirectory("skate-ren114").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Ren114")
                put("folder", dir.path)
                put("template", FeatureShowcaseTemplate.ID)
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            val failures = ArrayList<String>()
            for (view in VIEWS) {
                val runs = (1..RUNS).map { run -> capture(session, view, run) }
                failures += differences(view, runs)
                if (view.name == "particles") failures += particlesDrawn(runs.first())
            }
            assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    /** Every later run against the first, shot by shot: at most 1 LSB per channel. */
    private fun differences(view: View, runs: List<List<BufferedImage>>): List<String> =
        SHOTS.indices.flatMap { shot ->
            (1 until RUNS).mapNotNull { run ->
                val (maxDiff, pixels) = compare(runs.first()[shot], runs[run][shot])
                val label = "${view.name} frame ${SHOTS[shot]}, run 1 vs ${run + 1}"
                println("ren114 $label: max channel diff $maxDiff, $pixels px differ")
                if (maxDiff > 1) "$label: $pixels px differ (max $maxDiff)" else null
            }
        }

    /** Only the fire and smoke emitters change [EMITTER_BOX] (static ground and walls otherwise). */
    private fun particlesDrawn(shots: List<BufferedImage>): List<String> {
        val (_, moved) = compare(shots.first(), shots.last(), EMITTER_BOX)
        println("ren114 particles: frame 0 vs ${SHOTS.last()}: $moved px changed around the fire and smoke")
        if (moved >= MIN_PARTICLE_PIXELS) return emptyList()
        return listOf("the fire and smoke box barely changes ($moved px): no particles drawn")
    }

    private fun capture(session: EditorSession, view: View, run: Int): List<BufferedImage> {
        val result = CaptureOps.capture.invoke(session, buildJsonObject {
            put("scene", FeatureShowcaseTemplate.SCENE_NAME)
            put("at", SHOTS.joinToString(","))
            put("view", "${view.x},${view.y},${view.z}")
            put("yaw", 0f)
            put("pitch", view.pitch)
            put("ui", false)
            put("width", W)
            put("height", H)
            put("sheet", false)
        })
        assertTrue(result is OpResult.Ok, "$result")
        val data = (result as OpResult.Ok).data.jsonObject
        val projectDir = session.projectFile.parentFile
        return data["shots"]!!.jsonArray.mapIndexed { i, s ->
            val file = File(projectDir, s.jsonObject["path"]!!.jsonPrimitive.content)
            file.copyTo(File(keep, "${view.name}-run$run-f${SHOTS[i]}.png"), overwrite = true)
            ImageIO.read(file)
        }
    }

    /** Largest channel difference and how many pixels differ at all. */
    private fun compare(
        a: BufferedImage,
        b: BufferedImage,
        box: IntArray = intArrayOf(0, 0, a.width, a.height),
    ): Pair<Int, Int> {
        check(a.width == b.width && a.height == b.height)
        var max = 0
        var count = 0
        for (y in box[1] until box[3]) for (x in box[0] until box[2]) {
            val p = a.getRGB(x, y)
            val q = b.getRGB(x, y)
            if (p == q) continue
            count++
            for (shift in intArrayOf(0, 8, 16)) {
                max = maxOf(max, abs((p ushr shift and 0xFF) - (q ushr shift and 0xFF)))
            }
        }
        return max to count
    }

    private companion object {
        const val RUNS = 3
        const val MIN_PARTICLE_PIXELS = 150
        const val W = 480
        const val H = 270
        val SHOTS = listOf(0, 45, 90)

        /** x0, y0, x1, y1 (top-left origin) around the fire and smoke in the particles view. */
        val EMITTER_BOX = intArrayOf(135, 125, 235, 170)

        /** Free cameras south of the showcase areas (particles at x 22 z -12, nature at x -15 z -27), looking north. */
        val VIEWS = listOf(
            View("particles", 22f, 2.5f, -3f, 8f),
            View("nature", -15f, 3f, -17f, 12f),
        )
    }
}
