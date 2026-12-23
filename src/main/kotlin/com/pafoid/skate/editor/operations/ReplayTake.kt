package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.input.InputTimeline

class ReplayTake(val scene: Scene, val seconds: Double, val dt: Float, val timeline: InputTimeline?) {
    fun range(export: ReplayOps.Export): ReplayRange {
        val from = export.from.toDouble()
        val to = export.to?.toDouble() ?: seconds
        val range = ReplayRange.of(from, to, dt)
        val problem = when {
            to > seconds + dt -> "'to' ($to s) is after the end of the play ($seconds s)"
            to <= from -> "'to' ($to s) must be after 'from' ($from s)"
            to - from > ReplayOps.MAX_RANGE_SECONDS -> "At most ${ReplayOps.MAX_RANGE_SECONDS.toInt()} s in one video"
            (to - from) * export.fps < 1.0 -> "The range is shorter than one video frame"
            range.framesToRecord(dt, export.fps) > CaptureOps.MAX_FRAMES ->
                "At most ${CaptureOps.MAX_FRAMES} simulated frames"
            else -> null
        }
        return problem?.let { throw OpFailure(it) } ?: range
    }
}

object ReplayTakes {
    fun of(session: EditorSession, export: ReplayOps.Export): ReplayTake {
        val projectDir = session.projectFile.parentFile
        val scenario = export.scenario?.let { offline(it, read(it, session)) }
        val name = scenario?.scene ?: export.scene
        val dt = scenario?.dt ?: export.dt ?: QueryOps.DEFAULT_DT
        val seconds = scenario?.let { it.seconds ?: ((it.frames ?: QueryOps.DEFAULT_FRAMES) * dt.toDouble()) }
            ?: (export.seconds ?: export.to ?: ReplayOps.DEFAULT_SECONDS).toDouble()
        val input = scenario?.input ?: export.input
        return ReplayTake(
            name?.let(session::scene) ?: QueryOps.defaultScene(session),
            seconds,
            dt,
            input?.let { InputTimelines.load(it, projectDir) },
        )
    }

    private fun offline(path: String, scenario: Scenario): Scenario {
        if (scenario.net != null) throw OpFailure("Scenario $path has 'clients': a replay plays one game")
        return scenario
    }

    private fun read(path: String, session: EditorSession): Scenario {
        val projectDir = session.projectFile.parentFile
        val file = ScenarioOps.resolve(path, projectDir)
        val read = runCatching { ScenarioFiles.read(file, QueryOps.projectPath(file.path, projectDir)) }
        return read.getOrElse { e ->
            val line = (e as? ScenarioException)?.line ?: throw e
            throw OpFailure("Scenario $path, line $line: ${e.message}")
        }
    }
}
