package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.CaptureOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.templates.BigIslandTemplate
import com.pafoid.skate.testing.GpuTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.io.path.createTempDirectory
import kotlin.math.abs

/**
 * `scene.capture` over Big Island's streamed terrain, three times, gives the same pixels (within 1 LSB per channel).
 * A script flies the game camera east at [SPEED] m/s, so every frame wants new chunks while the shots are taken:
 * without the render host waiting for streaming to settle, frame 0 shows whatever chunks the workers had finished
 * and later shots whatever the moving rings had reached. The shots must also differ from each other (the camera
 * really moved). Images stay in `build/cli21`.
 *
 * Disabled until the terrain renderer draws its chunks in a fixed order: `TerrainRenderer.sync` returns an
 * `IdentityHashMap`'s values, so chunk seams (and which chunks get their scatter built first) change with identity
 * hashes and a few far pixels differ by 1-2 LSB between runs. With the chunks sorted by index the three runs are
 * bit-identical (CLI-21 probe); without the streaming settle, 80 000+ pixels differ.
 */
@GpuTest
@Disabled("CLI-21: needs the terrain chunks drawn in a fixed order (NEEDS REN)")
class StreamedTerrainCaptureGpuTest {
    private val keep = File("build/cli21").apply { mkdirs() }

    @Test
    fun StreamedTerrain_MovingCamera_ThreeCaptures_GiveTheSamePixels() {
        val dir = createTempDirectory("skate-cli21").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Cli21")
                put("folder", dir.path)
                put("template", BigIslandTemplate.ID)
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            // The controller entity runs this script instead of the crate one
            File(session.projectFile.parentFile, "Assets/Scripts/${BigIslandTemplate.SCRIPT_FILE}").writeText(FLYBY)

            val runs = (1..RUNS).map { run -> capture(session, run) }
            val failures = SHOTS.indices.flatMap { shot ->
                (1 until RUNS).mapNotNull { run ->
                    val (maxDiff, pixels) = compare(runs.first()[shot], runs[run][shot])
                    val label = "frame ${SHOTS[shot]}, run 1 vs ${run + 1}"
                    println("cli21 $label: max channel diff $maxDiff, $pixels px differ")
                    if (maxDiff > 1) "$label: $pixels px differ (max $maxDiff)" else null
                }
            }.toMutableList()
            val (_, moved) = compare(runs.first().first(), runs.first().last())
            println("cli21 frame 0 vs ${SHOTS.last()}: $moved px differ")
            if (moved < W * H / 10) failures += "the camera barely moved: $moved px differ from frame 0"
            assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun capture(session: EditorSession, run: Int): List<BufferedImage> {
        val result = CaptureOps.capture.invoke(session, buildJsonObject {
            put("scene", BigIslandTemplate.SCENE_NAME)
            put("at", SHOTS.joinToString(","))
            put("ui", false)
            put("width", W)
            put("height", H)
            put("sheet", false)
        })
        assertTrue(result is OpResult.Ok, "$result")
        val data = (result as OpResult.Ok).data.jsonObject
        assertTrue(data["errors"]!!.jsonArray.isEmpty(), "capture errors (a streaming timeout?): ${data["errors"]}")
        val projectDir = session.projectFile.parentFile
        return data["shots"]!!.jsonArray.mapIndexed { i, s ->
            val file = File(projectDir, s.jsonObject["path"]!!.jsonPrimitive.content)
            file.copyTo(File(keep, "run$run-f${SHOTS[i]}.png"), overwrite = true)
            ImageIO.read(file)
        }
    }

    /** Largest channel difference and how many pixels differ at all. */
    private fun compare(a: BufferedImage, b: BufferedImage): Pair<Int, Int> {
        check(a.width == b.width && a.height == b.height)
        var max = 0
        var count = 0
        for (y in 0 until a.height) for (x in 0 until a.width) {
            val p = a.getRGB(x, y)
            val q = b.getRGB(x, y)
            if (p == q) continue
            count++
            for (shift in intArrayOf(0, 8, 16)) max = maxOf(max, abs((p ushr shift and 0xFF) - (q ushr shift and 0xFF)))
        }
        return max to count
    }

    private companion object {
        const val RUNS = 3
        const val W = 480
        const val H = 270
        const val SPEED = 150f
        val SHOTS = listOf(0, 30, 60)

        val FLYBY = """
            // CLI-21 test: flies the free-fly camera east, so the streaming rings move every frame
            onUpdate { ctx, dt ->
                ctx.scene.find("Camera")?.transform?.position?.add(${SPEED}f * dt, 0f, 0f)
            }
        """.trimIndent()
    }
}
