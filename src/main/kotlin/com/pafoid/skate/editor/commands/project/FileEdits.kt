package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.assets.meta.AssetMeta
import java.io.File

internal class FileEdits private constructor(
    private val files: List<File>,
    private val before: List<ByteArray?>,
    private val delete: (File) -> Unit,
) {
    private var after: List<ByteArray?> = before
    private var kept = false

    val keptFiles: List<File> get() = if (kept) changedFiles() else emptyList()

    val isStillKept: Boolean get() = kept && files.any { it.isFile }

    fun written() {
        after = files.map(::contentOf)
    }

    fun mayUndo(): Boolean {
        kept = changedFiles().isNotEmpty()
        return !kept
    }

    fun undo(): Boolean = mayUndo().also { if (it) putBack() }

    fun putBack() = put(before)

    fun redo() = put(after)

    private fun changedFiles(): List<File> = files.zip(after).mapNotNull { (file, content) ->
        file.takeIf { it.isFile && !it.readBytes().contentEquals(content) }
    }

    private fun put(contents: List<ByteArray?>) = files.zip(contents).forEach { (file, content) ->
        when {
            content != null -> {
                file.parentFile?.mkdirs()
                file.writeBytes(content)
            }
            !file.isFile -> Unit
            AssetMeta.isSidecar(file) -> file.delete()
            else -> delete(file)
        }
    }

    companion object {
        fun before(vararg files: File, delete: (File) -> Unit = { it.delete() }): FileEdits =
            before(files.toList(), delete)

        fun before(files: List<File>, delete: (File) -> Unit = { it.delete() }): FileEdits =
            FileEdits(files, files.map(::contentOf), delete)

        fun created(vararg files: File, delete: (File) -> Unit = { it.delete() }): FileEdits =
            FileEdits(files.toList(), files.map { null }, delete).apply { written() }

        private fun contentOf(file: File): ByteArray? = file.takeIf { it.isFile }?.readBytes()
    }
}
