package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.editor.commands.KeepsChangedFiles
import java.io.File

class GenerateFractureCommand(
    private val obj: File,
    private val objText: String,
    private val fracture: File,
    private val fractureText: (modelReference: String) -> String,
    private val register: (File) -> String,
    private val delete: (File) -> Unit = { it.delete() },
) : ExecutionTrackedCommand, KeepsChangedFiles {
    private var edits: FileEdits? = null
    private var failure: String? = null

    override val keptFiles: List<File> get() = edits?.keptFiles.orEmpty()

    override fun execute() {
        if (edits?.isStillKept == true) return
        failure = null
        val made = FileEdits.before(obj, fracture, delete = delete)
        edits = made
        try {
            write(obj, objText)
            val reference = register(obj)
            write(fracture, fractureText(reference))
            register(fracture)
            made.written()
        } catch (e: Exception) {
            failure = e.message ?: e::class.java.simpleName
            runCatching { made.putBack() }
        }
    }

    private fun write(file: File, text: String) {
        file.parentFile?.mkdirs()
        file.writeText(text)
    }

    override fun undo() {
        if (failure == null) runCatching { edits?.undo() }
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = "Generate Fracture"
    override fun getTargetName(): String = obj.name
}
