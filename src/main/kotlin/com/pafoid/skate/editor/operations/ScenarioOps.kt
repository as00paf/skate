package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.assets.serialization.array
import com.pafoid.skate.engine.assets.serialization.double
import com.pafoid.skate.engine.assets.serialization.obj
import com.pafoid.skate.engine.assets.serialization.string
import com.pafoid.skate.engine.assets.serialization.strings
import com.pafoid.skate.engine.assets.serialization.textOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

object ScenarioOps {
    data class Run(val files: List<String>, val windowed: Boolean, val updateBaselines: Boolean = false)

    const val PASSED = "pass"
    const val FAILED = "fail"
    const val SKIPPED = "skipped"
    const val HEADLESS = "headless"
    const val WINDOWED = "windowed"

    private const val PATTERN = "${ScenarioFiles.DIR}/**/*${ScenarioFiles.EXTENSION}"
    private const val DESCRIPTION =
        "Runs scenario files (docs/scenarios.md): each plays a scene headless for some frames (scene.run) " +
            "or the real game in a window for some seconds (project.play, only with 'windowed'), with an input " +
            "timeline, then checks its expectations: tracked positions inside boxes, no ERROR log, script PASS " +
            "lines (with 'clients', a host and its clients online, also on every one of them), the 1% " +
            "low frame rate, shots against baseline images (expect.images: needs a display, writes a diff PNG and a " +
            "compare sheet per failed shot). Reports pass, fail or skip per expectation with its line in the " +
            "scenario file; any failure fails the call"

    val run = object : Operation<Run>(
        "scenario.run",
        DESCRIPTION,
        OpKind.FILE,
        listOf(
            OpParam(
                "scenarios", OpParamType.STRING, required = false,
                doc = "Comma-separated scenario files, relative to the working directory or the project " +
                    "(default: every $PATTERN in the project)",
            ),
            OpParam(
                "windowed", OpParamType.BOOL, required = false,
                doc = "Also run windowed scenarios ('seconds') in a real game window; without it they are skipped, " +
                    "so a run needs no display (default false)",
            ),
            OpParam(
                "updateBaselines", OpParamType.BOOL, required = false,
                doc = "Write this run's expect.images shots as the baselines instead of comparing them (default false)",
            ),
        ),
    ) {
        override fun parse(args: OpArgs): Run {
            val files = args.optString("scenarios")?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            return Run(files, args.bool("windowed", false), args.bool("updateBaselines", false))
        }

        override fun run(session: EditorSession, args: Run): OpResult {
            val projectDir = session.projectFile.parentFile
            val files = args.files.map { f -> resolve(f, projectDir) }
                .ifEmpty { ScenarioFiles.discover(projectDir) }
                .ifEmpty { throw OpFailure("No scenarios: the project has no $PATTERN files") }
            val reports = files.map { file ->
                runFile(session, file, QueryOps.projectPath(file.absolutePath, projectDir), args)
            }
            val failures = reports.flatMap { r ->
                r.checks.filter { it.status == ScenarioCheck.Status.FAIL }.map { r.path to it }
            }
            val data = buildJsonObject {
                put("passed", reports.count { it.status == PASSED })
                put("failed", reports.count { it.status == FAILED })
                put("skipped", reports.count { it.status == SKIPPED })
                putJsonArray("scenarios") { reports.forEach { add(it.toJson()) } }
                putJsonArray("errors") {
                    failures.forEach { (path, check) ->
                        add(buildJsonObject {
                            put("path", path)
                            put("line", check.line)
                            put("message", "${check.label}: ${check.detail}")
                        })
                    }
                }
            }
            val sheets = reports.mapNotNull { it.sheet }.map { OpAttachment(it, OpAttachment.PNG) }
            return OpResult.Ok(data, sheets, hasErrors = failures.isNotEmpty())
        }
    }

    private class Report(
        val path: String,
        val name: String,
        val mode: String,
        val status: String,
        val checks: List<ScenarioCheck>,
        val note: String? = null,
    ) {
        var sheet: File? = null

        fun toJson(): JsonObject = buildJsonObject {
            put("path", path)
            put("name", name)
            put("mode", mode)
            put("status", status)
            note?.let { put("note", it) }
            putJsonArray("checks") {
                checks.forEach { c ->
                    add(buildJsonObject {
                        put("line", c.line)
                        put("expect", c.label)
                        put("status", c.status.name.lowercase())
                        put("detail", c.detail)
                    })
                }
            }
        }
    }

    private fun runFile(session: EditorSession, file: File, path: String, args: Run): Report {
        val scenario = try {
            ScenarioFiles.read(file, path)
        } catch (e: ScenarioException) {
            val check = ScenarioCheck(e.line, "scenario", ScenarioCheck.Status.FAIL, e.message.orEmpty())
            val name = path.substringAfterLast('/').removeSuffix(ScenarioFiles.EXTENSION)
            return Report(path, name, "invalid", FAILED, listOf(check))
        }
        val mode = if (scenario.windowed) WINDOWED else HEADLESS
        val skip = scenario.windowed && !args.windowed
        val outcome = if (skip) null else play(session, scenario, args.updateBaselines)
        val checks = outcome?.let { ScenarioChecks.evaluate(scenario, it) }.orEmpty()
        val status = when {
            skip -> SKIPPED
            checks.any { it.status == ScenarioCheck.Status.FAIL } -> FAILED
            checks.any { it.status == ScenarioCheck.Status.SKIP } -> SKIPPED
            else -> PASSED
        }
        val note = when {
            skip -> "windowed scenario: run with 'windowed' (skate test --windowed) on a desktop"
            status == SKIPPED -> ScenarioImages.NO_CAPTURE
            else -> null
        }
        return Report(path, scenario.name, mode, status, checks, note).also { it.sheet = outcome?.imageSheet }
    }

    private fun play(session: EditorSession, scenario: Scenario, updateBaselines: Boolean): ScenarioOutcome = try {
        if (scenario.windowed) playWindowed(session, scenario) else playHeadless(session, scenario, updateBaselines)
    } catch (e: OpFailure) {
        ScenarioOutcome(runError = e.message.orEmpty())
    }

    private fun playHeadless(session: EditorSession, scenario: Scenario, updateBaselines: Boolean): ScenarioOutcome {
        val logger = session.engine.logger
        val before = logger.logs.lastOrNull()
        val frames = scenario.frames ?: QueryOps.DEFAULT_FRAMES
        val run = QueryOps.Run(
            scenario.scene, frames, scenario.dt, scenario.input, scenario.trackedEntities, scenario.net,
        )
        val data = when (val result = QueryOps.sceneRun.run(session, run)) {
            is OpResult.Ok -> result.data as JsonObject
            is OpResult.Failed -> throw OpFailure(result.message)
        }
        val entries = logger.logs.toList()
        val start = before?.let { b -> entries.indexOfFirst { it === b } + 1 } ?: 0
        val logs = entries.drop(start).map { ScenarioLog(it.level.name, it.message) }
        val tracked = data.obj("tracked")
        val positions = scenario.trackedEntities.associateWith { entity ->
            tracked?.array(entity)?.map { it.textOrNull()?.toFloatOrNull() ?: Float.NaN }
        }
        val unknown = data.strings("unknownActions")
        val images = scenario.expect.filterIsInstance<Expectation.Images>().firstOrNull()
            ?: return ScenarioOutcome(positions, logs, unknownActions = unknown)
        val out = CaptureOps.defaultOutDir(session.projectFile.parentFile, "scenarios", scenario.name)
        val shots = ScenarioImages.run(session, scenario, images, out, updateBaselines)
        return ScenarioOutcome(
            positions,
            logs + shots.errors.map { ScenarioLog("ERROR", "capture: $it") },
            unknownActions = unknown,
            images = shots.checks,
            imageSheet = shots.sheet,
        )
    }

    private fun playWindowed(session: EditorSession, scenario: Scenario): ScenarioOutcome {
        val projectDir = session.projectFile.parentFile
        val out = CaptureOps.defaultOutDir(projectDir, "scenarios", scenario.name)
        val seconds = checkNotNull(scenario.seconds) { "Windowed scenario '${scenario.name}' has no seconds" }
        val play = PlayOps.Play(
            scene = scenario.scene, seconds = seconds, hidden = false, width = null, height = null,
            input = scenario.input, shots = emptyList(), record = false, fps = PlayOps.MAX_RECORD_FPS, sheet = 0,
            keepFrames = false, build = null, out = out.absolutePath,
        )
        val data = when (val result = PlayOps.play.run(session, play)) {
            is OpResult.Ok -> result.data as JsonObject
            is OpResult.Failed -> throw OpFailure(result.message)
        }
        val exit = data.string("exit")
        if (exit != "ok") {
            val crash = data.string("crash")?.lineSequence()?.first()
            throw OpFailure("the game ended with '$exit'" + (crash?.let { ": $it" } ?: ""))
        }
        val logFile = data.obj("logs")?.string("log")
            ?.let { File(it).let { f -> if (f.isAbsolute) f else File(projectDir, it) } }
        val logs = if (logFile?.isFile == true) {
            PlayLogs.parse(logFile.readText()).filter { !it.isCrash }.map { ScenarioLog(it.level, it.message) }
        } else {
            data.strings("errors").map { ScenarioLog("ERROR", it) }
        }
        val low1 = data.obj("fps")?.double("low1")
        return ScenarioOutcome(logs = logs, fpsLow1 = low1, unknownActions = data.strings("unknownActions"))
    }

    internal fun resolve(path: String, projectDir: File): File {
        val inProject = File(projectDir, path)
        val given = File(path)
        return (if (!inProject.isFile && (given.isAbsolute || given.isFile)) given else inProject).absoluteFile
    }

    val all: List<Operation<*>> = listOf(run)
}
