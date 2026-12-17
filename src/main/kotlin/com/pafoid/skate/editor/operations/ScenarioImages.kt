package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.capture.CaptureImages
import com.pafoid.skate.editor.capture.ImageCompare
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.Locale

/**
 * `expect.images` of a headless scenario (CLI-19, docs/scenarios.md): the scene captured through `scene.capture` at
 * the expectation's frames, each shot held against its baseline ([ImageCompare]). A shot that differs leaves
 * `diff-<frame>.png` (differing pixels red on the faded baseline, masks blue) and a `compare.png` sheet (baseline,
 * shot and diff per failed shot) in the run's folder. With `updateBaselines` the shots become the baselines.
 */
internal object ScenarioImages {
    /** [checks]: one per shot; [errors]: what the capture logged; [sheet]: the compare sheet when a shot failed. */
    class Outcome(val checks: List<ScenarioCheck>, val errors: List<String> = emptyList(), val sheet: File? = null)

    const val SHEET = "compare.png"
    const val UPDATE_HINT = "skate test --update-baselines"

    private class Shot(val check: ScenarioCheck, val cells: List<CaptureImages.Cell> = emptyList())

    fun run(session: EditorSession, scenario: Scenario, e: Expectation.Images, outDir: File, update: Boolean): Outcome {
        val capture = CaptureOps.Capture(
            scene = scenario.scene,
            shots = e.frames,
            dt = scenario.dt,
            view = e.camera?.let(CaptureViewSpec::Camera) ?: CaptureViewSpec.Game,
            ui = e.ui,
            width = e.width,
            height = e.height,
            input = scenario.input,
            sheet = false,
            out = outDir.absolutePath,
        )
        val result = try {
            CaptureOps.capture.run(session, capture)
        } catch (failure: OpFailure) {
            OpResult.Failed(failure.message.orEmpty())
        }
        val data = when (result) {
            is OpResult.Ok -> result.data as JsonObject
            is OpResult.Failed -> return Outcome(e.frames.map { fail(e, it, "the capture failed: ${result.message}") })
        }
        val projectDir = session.projectFile.parentFile
        val written = (data["shots"] as? JsonArray).orEmpty().mapNotNull { s ->
            val shot = s as? JsonObject ?: return@mapNotNull null
            val frame = shot["frame"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val path = (shot["path"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            frame to File(path).let { if (it.isAbsolute) it else File(projectDir, path) }
        }.toMap()
        val errors = (data["errors"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val sheet = File(outDir, SHEET)
        val judge = Judge(e, outDir, sheet, update, projectDir)
        val shots = e.frames.map { frame ->
            written[frame]?.let { judge.shot(frame, it) }
                ?: Shot(fail(e, frame, "the capture wrote no shot of frame $frame"))
        }
        val cells = shots.flatMap { it.cells }
        val sheetFile = if (cells.isEmpty()) null else sheet.also { ImageCompare.writeSheet(cells, it) }
        return Outcome(shots.map { it.check }, errors, sheetFile)
    }

    /** One scenario's shots against [e]'s baselines; outputs go to [outDir], paths are shown from [projectDir]. */
    private class Judge(
        val e: Expectation.Images,
        val outDir: File,
        val sheet: File,
        val update: Boolean,
        val projectDir: File,
    ) {
        fun path(f: File) = QueryOps.projectPath(f.absolutePath, projectDir)

        fun shot(frame: Int, shotFile: File): Shot {
            val baseline = e.baseline(frame)
            return when {
                update -> {
                    baseline.absoluteFile.parentFile.mkdirs()
                    shotFile.copyTo(baseline, overwrite = true)
                    Shot(pass(e, frame, "baseline written: ${path(baseline)}"))
                }
                !baseline.isFile -> {
                    val detail = "no baseline ${path(baseline)}: check the shot ${path(shotFile)}, " +
                        "then run $UPDATE_HINT"
                    Shot(fail(e, frame, detail))
                }
                else -> compare(frame, baseline, shotFile)
            }
        }

        private fun compare(frame: Int, baseline: File, shotFile: File): Shot =
            when (val c = ImageCompare.compareFiles(baseline, shotFile, e.options)) {
                is ImageCompare.FileComparison.Unreadable -> Shot(fail(e, frame, "${path(c.file)} is not an image"))
                is ImageCompare.FileComparison.SizeChanged -> Shot(
                    fail(
                        e, frame,
                        "the baseline is ${c.baselineWidth}x${c.baselineHeight}, " +
                            "the shot ${c.shotWidth}x${c.shotHeight}: check the shot ${path(shotFile)}, " +
                            "then run $UPDATE_HINT",
                    ),
                )
                is ImageCompare.FileComparison.Compared -> judged(frame, baseline, c)
            }

        private fun judged(frame: Int, baseline: File, compared: ImageCompare.FileComparison.Compared): Shot {
            val result = compared.result
            val counts = "${result.different} of ${result.compared} pixels differ (${percent(result.share)}), " +
                "largest channel difference ${result.maxDelta}"
            if (result.matches) return Shot(pass(e, frame, "matches ${path(baseline)}: $counts"))
            val diffFile = File(outDir, "diff-%04d.png".format(Locale.ROOT, frame))
            compared.writeDiff(diffFile)
            val detail = "$counts, more than maxDiff ${percent(e.options.maxDiff)}; diff ${path(diffFile)}, " +
                "sheet ${path(sheet)} (baseline, shot, diff); if the change is intended, run $UPDATE_HINT"
            return Shot(fail(e, frame, detail), compared.cells("frame $frame"))
        }
    }

    private fun percent(share: Double) = "%.3f%%".format(Locale.ROOT, share * PERCENT)

    private const val PERCENT = 100

    private fun pass(e: Expectation.Images, frame: Int, detail: String) =
        ScenarioCheck(e.line, e.shotLabel(frame), ScenarioCheck.Status.PASS, detail)

    private fun fail(e: Expectation.Images, frame: Int, detail: String) =
        ScenarioCheck(e.line, e.shotLabel(frame), ScenarioCheck.Status.FAIL, detail)
}
