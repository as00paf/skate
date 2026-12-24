package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.KeepsChangedFiles
import com.pafoid.skate.editor.commands.SetValueCommand
import java.io.File

open class EditDataFileCommand<T>(
    private val file: File,
    before: T,
    after: T,
    private val write: (File, T) -> Unit,
    define: (T) -> Unit,
) : SetValueCommand<T>(before, after, { file.name }, define), KeepsChangedFiles {
    private var edits: FileEdits? = null

    override val keptFiles: List<File> get() = edits?.keptFiles.orEmpty()

    override fun execute() {
        if (edits?.isStillKept == true) return
        val made = FileEdits.before(file)
        file.parentFile?.mkdirs()
        write(file, after)
        made.written()
        edits = made
        super.execute()
    }

    override fun undo() {
        if (edits?.undo() == true) super.undo()
    }
}
