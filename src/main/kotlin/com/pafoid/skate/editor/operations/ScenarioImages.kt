package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.editor.capture.ImageCompare
import com.pafoid.skate.engine.assets.serialization.array
import com.pafoid.skate.engine.assets.serialization.int
import com.pafoid.skate.engine.assets.serialization.string
import com.pafoid.skate.engine.assets.serialization.strings
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.Locale

internal object ScenarioImages {
    class Outcome(val checks: List<ScenarioCheck>, val errors: List<String> = emptyList(), val sheet: File? = null)

    const val SHEET = "compare.png"
    const val UPDATE_HINT = "skate test --update-baselines"
    const val NO_CAPTURE = "images are not compared here: run 'skate test' to capture and compare them"

    private class Shot(val check: ScenarioCheck, val cells: List<CaptureImages.Cell> = emptyList())

    fun run(session: EditorSession, scenario: Scenario, e: Expectation.Images, outDir: File, update: Boolean): Outcome {
        if (!session.canCapture) {
            return Outcome(e.shots.map { ScenarioCheck(e.line, it.label, ScenarioCheck.Status.SKIP, NO_CAPTURE) })
        }
        val projectDir = session.projectFile.parentFile
        val sheet = File(outDir, SHEET)
        val judge = Judge(e, outDir, sheet, update, projectDir)
        val groups = e.shots.groupBy { it.view }.values.toList()
        val captures = groups.mapIndexed { i, group ->
            val dir = if (groups.size == 1) outDir else File(outDir, "view-${i + 1}")
            group to capture(session, scenario, e, group, dir)
        }
        val shots = captures.flatMap { (group, written) ->
            group.map { shot ->
                written[shot.frame]?.let { judge.shot(shot, it) }
                    ?: Shot(fail(e, shot, written.failure ?: "the capture wrote no shot of frame ${shot.frame}"))
            }
        }
        val cells = shots.flatMap { it.cells }
        val sheetFile = if (cells.isEmpty()) null else sheet.also { ImageCompare.writeSheet(cells, it) }
        return Outcome(shots.map { it.check }, captures.flatMap { it.second.errors }, sheetFile)
    }

    private class Written(
        val files: Map<Int, File>,
        val errors: List<String> = emptyList(),
        val failure: String? = null,
    ) {
        operator fun get(frame: Int) = files[frame]
    }

    private fun capture(
        session: EditorSession,
        scenario: Scenario,
        e: Expectation.Images,
        group: List<ImageShot>,
        dir: File,
    ): Written {
        val capture = CaptureOps.Capture(
            scene = scenario.scene,
            shots = group.map { it.frame }.distinct().sorted(),
            dt = scenario.dt,
            view = group.first().view,
            ui = e.ui,
            width = e.width,
            height = e.height,
            input = scenario.input,
            sheet = false,
            out = dir.absolutePath,
        )
        val result = try {
            CaptureOps.capture.run(session, capture)
        } catch (failure: OpFailure) {
            OpResult.Failed(failure.message.orEmpty())
        }
        val data = when (result) {
            is OpResult.Ok -> result.data as JsonObject
            is OpResult.Failed -> return Written(emptyMap(), failure = "the capture failed: ${result.message}")
        }
        val projectDir = session.projectFile.parentFile
        return Written(
            data.array("shots").orEmpty().mapNotNull { s ->
                val shot = s as? JsonObject ?: return@mapNotNull null
                val frame = shot.int("frame") ?: return@mapNotNull null
                val path = shot.string("path") ?: return@mapNotNull null
                frame to File(path).let { if (it.isAbsolute) it else File(projectDir, path) }
            }.toMap(),
            data.strings("errors"),
        )
    }

    private class Judge(
        val e: Expectation.Images,
        val outDir: File,
        val sheet: File,
        val update: Boolean,
        val projectDir: File,
    ) {
        fun path(f: File) = QueryOps.projectPath(f.absolutePath, projectDir)

        fun shot(shot: ImageShot, shotFile: File): Shot {
            val baseline = e.baseline(shot)
            return when {
                update -> {
                    baseline.absoluteFile.parentFile.mkdirs()
                    shotFile.copyTo(baseline, overwrite = true)
                    Shot(pass(e, shot, "baseline written: ${path(baseline)}"))
                }
                !baseline.isFile -> {
                    val detail = "no baseline ${path(baseline)}: check the shot ${path(shotFile)}, " +
                        "then run $UPDATE_HINT"
                    Shot(fail(e, shot, detail))
                }
                else -> compare(shot, baseline, shotFile)
            }
        }

        private fun compare(shot: ImageShot, baseline: File, shotFile: File): Shot =
            when (val c = ImageCompare.compareFiles(baseline, shotFile, e.options)) {
                is ImageCompare.FileComparison.Unreadable -> Shot(fail(e, shot, "${path(c.file)} is not an image"))
                is ImageCompare.FileComparison.SizeChanged -> Shot(
                    fail(
                        e, shot,
                        "the baseline is ${c.baselineWidth}x${c.baselineHeight}, " +
                            "the shot ${c.shotWidth}x${c.shotHeight}: check the shot ${path(shotFile)}, " +
                            "then run $UPDATE_HINT",
                    ),
                )
                is ImageCompare.FileComparison.Compared -> judged(shot, baseline, c)
            }

        private fun judged(shot: ImageShot, baseline: File, compared: ImageCompare.FileComparison.Compared): Shot {
            val result = compared.result
            val counts = "${result.different} of ${result.compared} pixels differ (${percent(result.share)}), " +
                "largest channel difference ${result.maxDelta}"
            if (result.matches) return Shot(pass(e, shot, "matches ${path(baseline)}: $counts"))
            val diffFile = File(outDir, shot.diffName)
            compared.writeDiff(diffFile)
            val detail = "$counts, more than maxDiff ${percent(e.options.maxDiff)}; diff ${path(diffFile)}, " +
                "sheet ${path(sheet)} (baseline, shot, diff); if the change is intended, run $UPDATE_HINT"
            return Shot(fail(e, shot, detail), compared.cells(shot.name ?: "frame ${shot.frame}"))
        }
    }

    private fun percent(share: Double) = "%.3f%%".format(Locale.ROOT, share * PERCENT)

    private const val PERCENT = 100

    private fun pass(e: Expectation.Images, shot: ImageShot, detail: String) =
        ScenarioCheck(e.line, shot.label, ScenarioCheck.Status.PASS, detail)

    private fun fail(e: Expectation.Images, shot: ImageShot, detail: String) =
        ScenarioCheck(e.line, shot.label, ScenarioCheck.Status.FAIL, detail)
}
