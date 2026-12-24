package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.KeepsChangedFiles
import com.pafoid.skate.engine.assets.meta.AssetMeta
import java.io.File

class CopyEngineAssetCommand(
    private val reference: String,
    private val copy: () -> File?,
    private val register: (File) -> Unit = {},
    private val delete: (File) -> Unit = { it.delete() },
    private val changed: () -> Unit = {},
) : ExecutionTrackedCommand, KeepsChangedFiles {
    var file: File? = null
        private set
    private var made: FileEdits? = null
    private var failure: String? = null

    override val keptFiles: List<File> get() = made?.keptFiles.orEmpty()

    override fun execute() {
        if (made?.isStillKept == true) return
        failure = try {
            if (made == null) firstCopy() else copyAgain()
        } catch (e: Exception) {
            e.message ?: e::class.java.simpleName
        }
        if (failure == null) changed()
    }

    private fun firstCopy(): String? {
        val target = copy() ?: return "$reference is already in the project, or the engine has no such file"
        file = target
        register(target)
        made = FileEdits.created(target, AssetMeta.sidecarOf(target), delete = delete)
        return null
    }

    private fun copyAgain(): String? {
        if (file?.exists() == true) return "$reference is already in the project"
        made?.redo()
        file?.let(register)
        return null
    }

    override fun undo() {
        if (failure != null) return
        if (runCatching { made?.undo() }.getOrNull() == true) changed()
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = "Copy into Project"
    override fun getTargetName(): String = reference.substringAfterLast('/')
}

class ReplaceWithEngineVersionCommand(
    private val files: List<File>,
    private val replace: (File) -> Boolean,
    private val changed: () -> Unit = {},
) : ExecutionTrackedCommand, KeepsChangedFiles {
    private var edits: Map<File, FileEdits> = emptyMap()
    private var failure: String? = null

    override val keptFiles: List<File> get() = edits.values.flatMap { it.keptFiles }

    var replaced: List<File> = emptyList()
        private set

    override fun execute() {
        failure = null
        val kept = edits.filterValues { it.isStillKept }
        val done = LinkedHashMap(kept)
        for (file in files - kept.keys) {
            val edit = FileEdits.before(file, AssetMeta.sidecarOf(file))
            if (runCatching { replace(file) }.getOrDefault(false)) {
                edit.written()
                done[file] = edit
            }
        }
        edits = done
        replaced = done.keys.toList()
        if (done.isEmpty()) {
            failure = "No engine copy could be replaced: ${files.joinToString { it.name }}"
            return
        }
        changed()
    }

    override fun undo() {
        if (failure != null) return
        edits.values.forEach { runCatching { it.undo() } }
        changed()
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = if (files.size == 1) "Replace with Engine Version" else "Update Engine Defaults"
    override fun getTargetName(): String = files.joinToString { it.name }
}
