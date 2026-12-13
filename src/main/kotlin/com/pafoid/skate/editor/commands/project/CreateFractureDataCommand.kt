package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import java.io.File

/**
 * Writes [content] to [file], creating it or replacing what it held (a model's `.skfracture`, made again after the
 * model changes).
 */
class CreateFractureDataCommand(
    private val file: File,
    private val content: String,
    private val register: (File) -> Unit = {},
    private val delete: (File) -> Unit = { it.delete() },
) : ExecutionTrackedCommand {
    private var previous: String? = null
    private var existed = false
    private var failure: String? = null

    override fun execute() {
        failure = null
        try {
            existed = file.isFile
            previous = if (existed) file.readText() else null
            file.parentFile?.mkdirs()
            file.writeText(content)
            register(file)
        } catch (e: Exception) {
            failure = e.message ?: e::class.java.simpleName
        }
    }

    override fun undo() {
        if (failure != null) return
        runCatching {
            val old = previous
            if (existed && old != null) file.writeText(old) else delete(file)
        }
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = "Create Fracture Data"
    override fun getTargetName(): String = file.name
}
