package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeepsChangedFiles
import com.pafoid.skate.editor.operations.OpFailure
import java.io.File
import java.io.IOException

internal class DefinitionSetChange<T>(
    val file: File,
    private val before: T,
    private val after: T,
    private val encode: (T) -> String,
    private val define: (T) -> Unit,
) {
    val isNoOp: Boolean get() = before == after

    fun write() {
        file.parentFile?.mkdirs()
        file.writeText(encode(after))
    }

    fun apply() = define(after)

    fun restore() = define(before)
}

internal class RenameDefinitionCommand(
    private val change: IdChange,
    private val sets: List<DefinitionSetChange<*>>,
    private val sceneEdits: List<SceneIdEdit<*, *>>,
    private val sceneFiles: List<File>,
    private val inSceneFiles: SceneFileIds?,
) : Command, KeepsChangedFiles {
    private var edits: FileEdits? = null

    override val keptFiles: List<File> get() = edits?.keptFiles.orEmpty()

    override fun execute() {
        if (edits?.isStillKept == true) return
        val files = sets.map { it.file } + sceneFiles
        val made = FileEdits.before(files)
        try {
            withNewTimes(files) {
                sets.forEach { it.write() }
                sceneFiles.forEach { file ->
                    inSceneFiles?.renamed(file.readText())?.let(file::writeText)
                }
                true
            }
        } catch (e: IOException) {
            made.putBack()
            throw OpFailure("Nothing was renamed: ${e.message}").apply { initCause(e) }
        }
        made.written()
        edits = made
        sets.forEach { it.apply() }
        sceneEdits.forEach { it.apply() }
    }

    override fun undo() {
        if (!withNewTimes(sets.map { it.file } + sceneFiles) { edits?.undo() == true }) return
        sets.forEach { it.restore() }
        sceneEdits.forEach { it.restore() }
    }

    private fun withNewTimes(files: List<File>, write: () -> Boolean): Boolean {
        val before = files.associateWith { it.lastModified() }
        val written = write()
        if (written) {
            before.forEach { (file, time) ->
                if (file.isFile && file.lastModified() <= time) file.setLastModified(time + TIME_STEP_MS)
            }
        }
        return written
    }

    override fun getDisplayName(): String = javaClass.simpleName

    override fun getTargetName(): String = "${change.from} → ${change.to}"

    private companion object {
        const val TIME_STEP_MS = 1000L
    }
}
