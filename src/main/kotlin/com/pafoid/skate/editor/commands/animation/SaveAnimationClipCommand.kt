package com.pafoid.skate.editor.commands.animation

import com.pafoid.skate.editor.animation.clipeditor.ClipDocument
import com.pafoid.skate.editor.commands.ExecuteOnlyCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Writes the edited clip back to its `.skanim` file. Execute-only: undo never rewrites files. */
class SaveAnimationClipCommand(private val document: ClipDocument) : ExecuteOnlyCommand, ReportsFailure {
    private var failure: String? = null

    override fun execute() {
        failure = null
        val clip = document.clip
        try {
            val text = SkAnimFormat.encode(clip)
            document.file.parentFile?.mkdirs()
            // Write next to the file, then replace it, so a failed write never leaves half a clip.
            val tmp = File(document.file.parentFile, document.file.name + ".tmp")
            tmp.writeText(text)
            Files.move(tmp.toPath(), document.file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            document.markSaved(clip)
        } catch (e: Exception) {
            failure = e.message ?: e.javaClass.simpleName
        }
    }

    override fun undo() {}
    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override val errorTitleKey: String get() = "error.animation_editor.save_failed"
    override fun getDisplayName(): String = "Save Animation Clip"
    override fun getTargetName(): String = document.file.name
}
