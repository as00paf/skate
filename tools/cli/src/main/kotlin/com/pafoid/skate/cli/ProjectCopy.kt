package com.pafoid.skate.cli

import com.pafoid.skate.editor.operations.CaptureOps
import com.pafoid.skate.editor.operations.OpFailure
import com.pafoid.skate.engine.assets.project.ProjectLayout
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.COPY_ATTRIBUTES
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.io.path.createTempDirectory

internal class ProjectCopy private constructor(
    private val original: File,
    private val temp: File,
    private val log: (String) -> Unit,
) : AutoCloseable {
    private val root = original.parentFile
    private val copy = File(temp, root.name.ifEmpty { "project" })
    private val inProject: MutableMap<String, FileStamp> = ConcurrentHashMap()
    private val copied: MutableMap<String, FileStamp> = ConcurrentHashMap()
    private val folders = HashSet<String>()
    private val arguments = CopyArguments(original, copy, ::lend)
    private val toProject = PathSwap(listOf(copy), root) { it }

    val projectFile = File(copy, original.name)

    fun shown(text: String): String = toProject.apply(text)

    fun args(id: String, args: JsonObject, dryRun: Boolean): JsonObject {
        val mapped = arguments.map(id, args)
        if (dryRun) arguments.outputsInProject(id, mapped).firstOrNull { !isOutput(it) }?.let(::refuseOutput)
        return mapped
    }

    private fun refuseOutput(path: String): Nothing = throw OpFailure(
        "a dry run cannot keep files in '${path.ifEmpty { "." }}': write to a folder in ${CaptureOps.CAPTURES_DIR}/ " +
            "or ${ProjectLayout.BUILDS_DIR}/, or outside the project",
    )

    private fun lend(path: String) {
        if (!isLeftOut(path)) return
        val sources = File(root, path).walkTopDown().toList()
        val wanted = sources.filter { file ->
            val relative = file.relativeTo(root).path
            if (file.isDirectory) folders += relative
            file.isFile && relative !in copied && !File(copy, relative).exists()
        }
        copyFiles(wanted).forEach { log("skate: could not copy $it") }
    }

    private fun copyProject(needsAll: Boolean) {
        OUTPUTS.map { File(root, it) }.forEach { inProject += scan(it, root).files }
        val sources = root.walkTopDown().onEnter { it == root || !isLeftOut(it.relativeTo(root).path) }.toList()
        val dirs = sources.filter { it.isDirectory } + OUTPUTS.map { File(root, it) }.filter { it.isDirectory }
        dirs.map { it.relativeTo(root).path }.forEach { path ->
            folders += path
            File(copy, path).mkdirs()
        }
        val failed = copyFiles(sources.filter { it.isFile })
        if (failed.isEmpty()) return
        val names = named(failed)
        if (needsAll) throw OpFailure("nothing was run: could not copy ${failed.size} project file(s): $names")
        log("skate: runs without ${failed.size} file(s) it could not copy: $names")
    }

    private fun copyFiles(files: List<File>): List<String> {
        val failed = ConcurrentLinkedQueue<String>()
        files.parallelStream().forEach { source ->
            val path = source.relativeTo(root).path
            val target = File(copy, path)
            try {
                target.parentFile.mkdirs()
                Files.copy(source.toPath(), target.toPath(), REPLACE_EXISTING, COPY_ATTRIBUTES)
                FileStamp.of(target)?.let {
                    copied[path] = it
                    inProject[path] = it
                }
            } catch (e: IOException) {
                if (source.exists()) failed += "$path ($e)"
            }
        }
        return failed.toList()
    }

    fun save() {
        val now = scan(copy, copy)
        val written = now.files.filter { (path, stamp) -> copied[path] != stamp }.keys
        val (goneFromCache, deleted) = (copied.keys - now.files.keys).partition(::isCache)
        ProjectSave(copy, root, inProject, ::isOutput).run(
            ProjectChanges(
                written = written.filterNot(::isCache).sorted(),
                deleted = deleted.sorted(),
                newFolders = (now.folders - folders).filterNot(::isCache).sorted(),
                goneFolders = (folders - now.folders).filterNot(::isCache).sortedByDescending { it.length },
            ),
        )
        goneFromCache.map { File(root, it) to inProject[it] }
            .filter { (file, stamp) -> FileStamp.of(file) == stamp }.forEach { (file, _) -> file.delete() }
    }

    private fun keepOutputs() {
        val files = (OUTPUTS + CACHE).flatMap { scan(File(copy, it), copy).files.entries }
        files.filter { (path, stamp) -> copied[path] != stamp }.forEach { (path, _) ->
            val target = File(root, path)
            if (FileStamp.of(target) != inProject[path]) {
                if (!isCache(path)) log("skate: did not replace the output ${target.path}: another program changed it")
                return@forEach
            }
            try {
                target.parentFile.mkdirs()
                target.setWritable(true)
                Files.move(File(copy, path).toPath(), target.toPath(), REPLACE_EXISTING)
            } catch (e: IOException) {
                log("skate: could not keep the output ${target.path} ($e)")
            }
        }
    }

    override fun close() {
        try {
            keepOutputs()
        } finally {
            temp.deleteRecursively()
        }
    }

    private class Scan(val files: Map<String, FileStamp>, val folders: Set<String>)

    companion object {
        private const val PREFIX = "skate-copy"
        private const val ABANDONED_MILLIS = 24L * 60 * 60 * 1000
        private const val CACHE = "${ProjectLayout.HIDDEN_DIR}/cache"
        private val OUTPUTS =
            listOf(ProjectLayout.BUILDS_DIR, CaptureOps.CAPTURES_DIR, CopyArguments.PLAY_DIR)
        private val LEFT_OUT = OUTPUTS + ".git"

        private fun isCache(path: String) = File(path).startsWith(File(CACHE))

        private fun isOutput(path: String) = OUTPUTS.any { File(path).startsWith(File(it)) }

        private fun isLeftOut(path: String) =
            LEFT_OUT.any { File(path).startsWith(File(it)) } || ProjectSave.isWorkFolder(path)

        fun of(projectFile: File, needsAll: Boolean, log: (String) -> Unit): ProjectCopy {
            val temp = try {
                createTempDirectory(PREFIX).toFile().canonicalFile
            } catch (e: IOException) {
                throw OpFailure("could not copy the project: ${e.message}").apply { initCause(e) }
            }
            deleteAbandoned(temp.parentFile)
            var ready = false
            try {
                return ProjectCopy(projectFile.absoluteFile.normalize(), temp, log).apply {
                    copyProject(needsAll)
                    ready = true
                }
            } finally {
                if (!ready) temp.deleteRecursively()
            }
        }

        private fun deleteAbandoned(tempFolder: File) {
            val before = System.currentTimeMillis() - ABANDONED_MILLIS
            tempFolder.listFiles { f -> f.isDirectory && f.name.startsWith(PREFIX) && f.lastModified() < before }
                .orEmpty().forEach { it.deleteRecursively() }
        }

        private fun scan(folder: File, base: File): Scan {
            val files = HashMap<String, FileStamp>()
            val folders = HashSet<String>()
            folder.walkTopDown().forEach { file ->
                val path = file.relativeTo(base).path
                val stamp = FileStamp.of(file)
                if (stamp != null) files[path] = stamp else if (file.isDirectory) folders += path
            }
            return Scan(files, folders)
        }
    }
}
