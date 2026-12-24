package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.CaptureOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.templates.BigIslandTemplate
import com.pafoid.skate.testing.GpuTest
import com.pafoid.skate.testing.orFail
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

@GpuTest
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
            File(session.projectFile.parentFile, "Assets/Scripts/${BigIslandTemplate.SCRIPT_FILE}").writeText(FLYBY)

            val runs = (1..RUNS).map { run -> capture(session, run) }
            val failures = SHOTS.indices.flatMap { shot ->
                (1 until RUNS).mapNotNull { run ->
                    val (maxDiff, pixels) = compare(runs.first()[shot], runs[run][shot])
                    val label = "frame ${SHOTS[shot]}, run 1 vs ${run + 1}"
                    println("cli21 $label: max channel diff $maxDiff, $pixels px differ")
                    if (pixels > 0) "$label: $pixels px differ (max $maxDiff)" else null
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
        val errors = data["errors"].orFail().jsonArray
        assertTrue(errors.isEmpty(), "capture errors (a streaming timeout?): $errors")
        val projectDir = session.projectFile.parentFile
        return data["shots"].orFail().jsonArray.mapIndexed { i, s ->
            val file = File(projectDir, s.jsonObject["path"].orFail().jsonPrimitive.content)
            file.copyTo(File(keep, "run$run-f${SHOTS[i]}.png"), overwrite = true)
            ImageIO.read(file)
        }
    }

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
