package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.KeepsChangedFiles
import java.io.File

class CreateFractureDataCommand(
    private val file: File,
    private val content: String,
    private val register: (File) -> Unit = {},
    private val delete: (File) -> Unit = { it.delete() },
) : ExecutionTrackedCommand, KeepsChangedFiles {
    private var edits: FileEdits? = null
    private var failure: String? = null

    override val keptFiles: List<File> get() = edits?.keptFiles.orEmpty()

    override fun execute() {
        if (edits?.isStillKept == true) return
        failure = null
        try {
            val made = FileEdits.before(file, delete = delete)
            file.parentFile?.mkdirs()
            file.writeText(content)
            made.written()
            edits = made
            register(file)
        } catch (e: Exception) {
            failure = e.message ?: e::class.java.simpleName
        }
    }

    override fun undo() {
        if (failure != null) return
        runCatching { edits?.undo() }
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = "Create Fracture Data"
    override fun getTargetName(): String = file.name
}
