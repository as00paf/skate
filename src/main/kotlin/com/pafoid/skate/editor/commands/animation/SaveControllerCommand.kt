package com.pafoid.skate.editor.commands.animation

import com.pafoid.skate.editor.animation.controllereditor.ControllerDocument
import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class SaveControllerCommand(
    private val document: ControllerDocument,
    private val projectRoot: File? = null,
) : ExecuteOnlyCommand, ReportsFailure {
    private var failure: String? = null

    override fun execute() {
        failure = null
        val file = document.file ?: run { failure = "read-only"; return }
        try {
            val asset = document.asset.withClipReferences(projectRoot)
            write(file, asset.toJson())
            document.replace(asset)
            document.markSaved(asset)
        } catch (e: Exception) {
            failure = e.message ?: e.javaClass.simpleName
        }
    }

    override fun undo() {}
    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override val errorTitleKey: String get() = "error.animator_window.save_failed"
    override fun getDisplayName(): String = "Save Animator Controller"
    override fun getTargetName(): String = document.displayName

    companion object {
        fun write(file: File, text: String) {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(text)
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
