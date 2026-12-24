package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.ExportArt
import com.pafoid.skate.engine.utils.ExportNotice
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.PackEstimate
import com.pafoid.skate.engine.utils.ProjectExporter
import java.io.File

class ExportSummary(
    private val runAsync: (() -> Unit) -> Unit,
    private val runOnMain: (() -> Unit) -> Unit,
    private val compute: (Project, ExportOptions) -> Pair<ExportArt, PackEstimate> = { p, o ->
        val exporter = ProjectExporter(LoggerService())
        exporter.art(p) to exporter.estimate(p, o)
    },
) {
    data class Snapshot(val art: ExportArt, val estimate: PackEstimate, val warnings: List<ExportNotice>)

    private data class Key(
        val projectPath: String, val iconPath: String, val splashPath: String, val splashSeconds: Float,
        val physicsBackend: String, val options: ExportOptions, val staleJar: String?,
    )

    @Volatile
    var snapshot: Snapshot? = null
        private set

    @Volatile
    var computing: Boolean = false
        private set

    private var requested: Key? = null
    private var running: Key? = null

    fun refresh(project: Project, options: ExportOptions, staleJar: File?) {
        val key = Key(project.projectPath, project.iconPath, project.splashPath, project.splashSeconds,
            project.physicsBackend.name, options, staleJar?.path)
        if (key == requested) return
        requested = key
        if (running != null) return
        start(project, options, staleJar, key)
    }

    fun clear() {
        snapshot = null
        requested = null
    }

    private fun start(project: Project, options: ExportOptions, staleJar: File?, key: Key) {
        running = key
        computing = true
        val copy = project.copy()
        runAsync {
            val result = runCatching { compute(copy, options) }.getOrNull()
            runOnMain {
                running = null
                computing = false
                if (result != null && requested == key) {
                    snapshot = Snapshot(result.first, result.second, ProjectExporter.warnings(copy, result.first, staleJar))
                }
                if (requested != key) requested = null
            }
        }
    }
}
