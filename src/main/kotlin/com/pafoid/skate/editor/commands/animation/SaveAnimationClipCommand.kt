package com.pafoid.skate.editor.commands.animation

import com.pafoid.skate.editor.animation.clipeditor.ClipDocument
import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.operations.OpKind
import com.pafoid.skate.engine.animation.edit.SkAnimFormat

class SaveAnimationClipCommand(private val document: ClipDocument) : Command {
    override val opKind: OpKind get() = OpKind.FILE

    private var failure: String? = null

    override fun execute() {
        failure = null
        val clip = document.clip
        try {
            SaveControllerCommand.write(document.file, SkAnimFormat.encode(clip))
            document.markSaved(clip)
        } catch (e: Exception) {
            failure = e.message ?: e.javaClass.simpleName
        }
    }

    override fun undo() {}
    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override val errorTitleKey: String get() = "error.animation_editor.save_failed"
    override fun getTargetName(): String = document.file.name
}
