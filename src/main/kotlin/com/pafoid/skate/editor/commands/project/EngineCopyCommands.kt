package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.ExecutionTrackedCommand
import com.pafoid.skate.engine.assets.meta.AssetMeta
import java.io.File

/** A file and its `.meta` sidecar as they were (bytes, or absent), to put back on undo. */
internal class FileBackup(val file: File) {
    private val sidecar = AssetMeta.sidecarOf(file)
    private val bytes: ByteArray? = file.takeIf { it.isFile }?.readBytes()
    private val meta: ByteArray? = sidecar.takeIf { it.isFile }?.readBytes()

    fun restore() {
        put(file, bytes)
        put(sidecar, meta)
    }

    private fun put(target: File, content: ByteArray?) {
        if (content == null) {
            target.delete()
        } else {
            target.parentFile?.mkdirs()
            target.writeBytes(content)
        }
    }
}

/**
 * Asset Browser › Copy into Project (EDT-93, AST-26 §4.3, §8): copies the engine default [reference] into the project,
 * where it becomes the override of its `engine:` reference (scenes keep the reference and now use the copy). Undo
 * deletes the copy and its `.meta`, so the engine's file is used again; redo puts back the same copy (same GUID).
 *
 * [copy] makes the copy (`EngineAssetCopier.copy`), null when the project already has one or the engine has no such
 * file. [changed] runs after every change on disk (refresh the `engine:` resolution and the Asset Browser).
 */
class CopyEngineAssetCommand(
    private val reference: String,
    private val copy: () -> File?,
    private val register: (File) -> Unit = {},
    private val delete: (File) -> Unit = { AssetMeta.sidecarOf(it).delete(); it.delete() },
    private val changed: () -> Unit = {},
) : ExecutionTrackedCommand {
    /** The copy, once made. */
    var file: File? = null
        private set
    private var made: FileBackup? = null
    private var failure: String? = null

    override fun execute() {
        failure = null
        val again = made
        try {
            if (again != null) {
                again.restore()
                register(again.file)
            } else {
                val target = copy() ?: run {
                    failure = "$reference is already in the project, or the engine has no such file"
                    return
                }
                file = target
                made = FileBackup(target)
                register(target)
            }
        } catch (e: Exception) {
            failure = e.message ?: e::class.java.simpleName
            return
        }
        changed()
    }

    override fun undo() {
        if (failure != null) return
        file?.let { runCatching { delete(it) } }
        changed()
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = "Copy into Project"
    override fun getTargetName(): String = reference.substringAfterLast('/')
}

/**
 * Asset Browser › Replace with Engine Version, and the "Update" of the newer-engine-defaults banner (EDT-93, AST-26
 * §4.5): overwrites each project copy in [files] with the engine's file ([replace], `EngineAssetCopier.replaceWithEngine`).
 * One undo step puts every copy and its `.meta` back, user edits included: nothing is lost by replacing.
 */
class ReplaceWithEngineVersionCommand(
    private val files: List<File>,
    private val replace: (File) -> Boolean,
    private val changed: () -> Unit = {},
) : ExecutionTrackedCommand {
    private var backups: List<FileBackup> = emptyList()
    private var failure: String? = null

    /** The copies actually replaced by the last [execute]. */
    var replaced: List<File> = emptyList()
        private set

    override fun execute() {
        failure = null
        val before = files.map { FileBackup(it) }
        val done = ArrayList<File>()
        val kept = ArrayList<FileBackup>()
        files.zip(before).forEach { (file, backup) ->
            if (runCatching { replace(file) }.getOrDefault(false)) {
                done += file
                kept += backup
            }
        }
        backups = kept
        replaced = done
        if (done.isEmpty()) {
            failure = "No engine copy could be replaced: ${files.joinToString { it.name }}"
            return
        }
        changed()
    }

    override fun undo() {
        if (failure != null) return
        backups.forEach { runCatching { it.restore() } }
        changed()
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override fun getDisplayName(): String = if (files.size == 1) "Replace with Engine Version" else "Update Engine Defaults"
    override fun getTargetName(): String = files.joinToString { it.name }
}
