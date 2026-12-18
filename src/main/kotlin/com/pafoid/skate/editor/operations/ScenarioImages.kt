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
 * `expect.images` of a headless scenario (CLI-19, docs/scenarios.md): the scene captured through `scene.capture` for
 * the expectation's shots (one capture per view, CLI-30), each shot held against its baseline ([ImageCompare]). A
 * shot that differs leaves `diff-<frame>.png` or `diff-<name>.png` (differing pixels red on the faded baseline, masks
 * blue) and a `compare.png` sheet (baseline, shot and diff per failed shot) in the run's folder. With
 * `updateBaselines` the shots become the baselines.
 */
internal object ScenarioImages {
    /** [checks]: one per shot; [errors]: what the capture logged; [sheet]: the compare sheet when a shot failed. */
    class Outcome(val checks: List<ScenarioCheck>, val errors: List<String> = emptyList(), val sheet: File? = null)

    const val SHEET = "compare.png"
    const val UPDATE_HINT = "skate test --update-baselines"

    private class Shot(val check: ScenarioCheck, val cells: List<CaptureImages.Cell> = emptyList())

    fun run(session: EditorSession, scenario: Scenario, e: Expectation.Images, outDir: File, update: Boolean): Outcome {
        val projectDir = session.projectFile.parentFile
        val sheet = File(outDir, SHEET)
        val judge = Judge(e, outDir, sheet, update, projectDir)
        val groups = e.shots.groupBy { it.view }.values.toList()
        // One capture per view (CLI-30): the same scene, input and step, so every view sees the same frames.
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

    /** The shot files of one capture by frame and what it logged; [failure] says why there are none. */
    private class Written(
        val files: Map<Int, File>,
        val errors: List<String> = emptyList(),
        val failure: String? = null,
    ) {
        operator fun get(frame: Int) = files[frame]
    }

    /** `scene.capture` of [group]'s frames through their (shared) view into [dir]. */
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
            (data["shots"] as? JsonArray).orEmpty().mapNotNull { s ->
                val shot = s as? JsonObject ?: return@mapNotNull null
                val frame = shot["frame"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
                val path = (shot["path"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                frame to File(path).let { if (it.isAbsolute) it else File(projectDir, path) }
            }.toMap(),
            (data["errors"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
        )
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
