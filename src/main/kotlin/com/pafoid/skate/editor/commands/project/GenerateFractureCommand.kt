package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import java.io.File

/**
 * Saves a generated fracture: the pieces' model [obj] with [objText], then the `.skfracture` [fracture], whose text
 * [fractureText] names the model by the reference [register] gave it (its GUID).
 */
class GenerateFractureCommand(
    private val obj: File,
    private val objText: String,
    private val fracture: File,
    private val fractureText: (modelReference: String) -> String,
    private val register: (File) -> String,
    private val delete: (File) -> Unit = { it.delete() },
) : ExecutionTrackedCommand {
    private class Previous(val existed: Boolean, val text: String?)

    private val previous = HashMap<File, Previous>()
    private var failure: String? = null

    override fun execute() {
        failure = null
        previous.clear()
        try {
            write(obj, objText)
            val reference = register(obj)
            write(fracture, fractureText(reference))
            register(fracture)
        } catch (e: Exception) {
            failure = e.message ?: e::class.java.simpleName
            undo()
        }
    }

    private fun write(file: File, text: String) {
        previous[file] = Previous(file.isFile, if (file.isFile) file.readText() else null)
        file.parentFile?.mkdirs()
        file.writeText(text)
    }

    override fun undo() {
        for ((file, old) in previous) {
            runCatching { if (old.existed && old.text != null) file.writeText(old.text) else delete(file) }
        }
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = "Generate Fracture"
    override fun getTargetName(): String = obj.name
}
