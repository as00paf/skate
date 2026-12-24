package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.replaceWithRetry
import java.io.File
import java.io.IOException
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.COPY_ATTRIBUTES
import java.util.concurrent.CountDownLatch
import kotlin.io.path.createTempDirectory

private const val MAX_NAMED = 5

internal fun named(paths: List<String>): String =
    paths.take(MAX_NAMED).joinToString() + if (paths.size > MAX_NAMED) " and ${paths.size - MAX_NAMED} more" else ""

internal data class FileStamp(val size: Long, val modified: Long) {
    companion object {
        fun of(file: File): FileStamp? = if (file.isFile) FileStamp(file.length(), file.lastModified()) else null
    }
}

internal class ProjectChanges(
    val written: List<String>,
    val deleted: List<String>,
    val newFolders: List<String> = emptyList(),
    val goneFolders: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = listOf(written, deleted, newFolders, goneFolders).all { it.isEmpty() }
}

internal class ProjectSave(
    private val copy: File,
    private val root: File,
    private val before: Map<String, FileStamp>,
    private val isOutput: (String) -> Boolean = { false },
) {
    private val saved = LinkedHashMap<String, FileStamp?>()
    private val madeFolders = ArrayList<File>()

    fun run(changes: ProjectChanges) {
        if (changes.isEmpty) return
        val clashes = changes.deleted.filter { changedMeanwhile(it, null) } +
            changes.written.filter { path ->
                val onlyCaseChanges = path !in before && changes.deleted.any { it.equals(path, ignoreCase = true) }
                !onlyCaseChanges && changedMeanwhile(path, File(copy, path))
            }
        if (clashes.isNotEmpty()) {
            throw OpFailure("nothing was saved, because another program also changed ${named(clashes)}: run it again")
        }
        untilDone {
            val work = workFolder()
            try {
                changes.written.forEach { move(File(copy, it), File(work, "$NEW/$it")) }
                File(work, OLD).mkdirs()
                apply(changes, work)
                work.deleteRecursively()
            } catch (e: IOException) {
                throw OpFailure(undo(work, e)).apply { initCause(e) }
            }
        }
    }

    private fun workFolder(): File = try {
        val parent = File(root, WORK_PARENT).apply { mkdirs() }
        createTempDirectory(parent.toPath(), "$WORK_PREFIX${ProcessHandle.current().pid()}-").toFile()
    } catch (e: IOException) {
        throw OpFailure("nothing was saved: $e").apply { initCause(e) }
    }

    private fun apply(changes: ProjectChanges, work: File) {
        changes.deleted.forEach { path ->
            refuseIfChanged(path, null)
            val target = File(root, path)
            if (!target.exists()) return@forEach
            move(target, File(work, "$OLD/$path"))
            saved[path] = null
        }
        changes.written.forEach { path ->
            val source = File(work, "$NEW/$path")
            val target = File(root, path)
            refuseIfChanged(path, source)
            if (target.exists()) {
                val old = File(work, "$OLD/$path").apply { parentFile.mkdirs() }
                Files.copy(target.toPath(), old.toPath(), COPY_ATTRIBUTES)
            }
            makeFolders(target.parentFile)
            val stamp = FileStamp.of(source)
            if (isOutput(path)) target.setWritable(true)
            replaceWithRetry(source, target)
            saved[path] = stamp
        }
        changes.newFolders.forEach { makeFolders(File(root, it)) }
        changes.goneFolders.forEach { File(root, it).delete() }
    }

    private fun undo(work: File, cause: IOException): String {
        val left = saved.entries.reversed().filterNot { (path, stamp) ->
            val target = File(root, path)
            val old = File(work, "$OLD/$path")
            when {
                FileStamp.of(target) != stamp -> false
                old.isFile -> {
                    target.setWritable(true)
                    runCatching { move(old, target) }.isSuccess
                }
                else -> target.delete()
            }
        }.map { it.key }
        madeFolders.asReversed().forEach { it.delete() }
        if (left.isEmpty()) {
            work.deleteRecursively()
            return "nothing was saved: $cause"
        }
        return "the save failed ($cause) and could not put back ${named(left)}: " +
            "the earlier files are in ${File(work, OLD).path}"
    }

    private fun changedMeanwhile(path: String, ours: File?): Boolean {
        val target = File(root, path)
        val now = FileStamp.of(target)
        return when {
            target.isDirectory -> true
            now == before[path] -> false
            ours == null -> now != null
            now == null -> true
            else -> runCatching { Files.mismatch(target.toPath(), ours.toPath()) != -1L }.getOrDefault(true)
        }
    }

    private fun refuseIfChanged(path: String, ours: File?) {
        if (changedMeanwhile(path, ours)) throw FileSystemException(path, null, "another program changed it")
    }

    private fun move(from: File, to: File) {
        to.parentFile.mkdirs()
        replaceWithRetry(from, to)
    }

    private fun makeFolders(folder: File) {
        val missing = generateSequence(folder) { it.parentFile }.takeWhile { !it.exists() }.toList().asReversed()
        folder.mkdirs()
        madeFolders += missing
    }

    private fun untilDone(block: () -> Unit) {
        val done = CountDownLatch(1)
        val waitOnExit = Thread { done.await() }
        Runtime.getRuntime().addShutdownHook(waitOnExit)
        try {
            block()
        } finally {
            done.countDown()
            runCatching { Runtime.getRuntime().removeShutdownHook(waitOnExit) }
        }
    }

    companion object {
        private const val WORK_PARENT = "${ProjectLayout.HIDDEN_DIR}/cache"
        private const val WORK_PREFIX = "batch-"
        private const val NEW = "new"
        private const val OLD = "old"

        fun isWorkFolder(path: String): Boolean =
            File(path).let { it.parentFile == File(WORK_PARENT) && it.name.startsWith(WORK_PREFIX) }

        fun refuseAfterInterruption(root: File) {
            val stopped = File(root, WORK_PARENT).listFiles { f -> f.isDirectory && f.name.startsWith(WORK_PREFIX) }
                .orEmpty().filterNot { isRunning(it.name.removePrefix(WORK_PREFIX).substringBefore('-')) }
            val (halfway, unused) = stopped.partition { File(it, OLD).exists() }
            unused.forEach { it.deleteRecursively() }
            val work = halfway.firstOrNull() ?: return
            throw OpFailure(
                "an earlier batch was stopped while it saved, so the project may hold only part of its changes. " +
                    "${File(work, OLD).path} holds the files it replaced or deleted and ${File(work, NEW).path} " +
                    "those it had not saved yet: copy the ones you want into the project, then delete ${work.path}",
            )
        }

        private fun isRunning(pid: String): Boolean =
            pid.toLongOrNull()?.let { ProcessHandle.of(it).isPresent } == true
    }
}
