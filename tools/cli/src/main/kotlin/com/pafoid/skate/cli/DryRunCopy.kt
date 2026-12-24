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
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.io.path.createTempDirectory

internal class DryRunCopy private constructor(
    private val original: File,
    private val temp: File,
    private val log: (String) -> Unit,
) : AutoCloseable {
    private data class Stamp(val size: Long, val modified: Long)

    private val root = original.parentFile
    private val copy = File(temp, root.name.ifEmpty { "project" })
    private val lent = HashMap<String, Stamp>()
    private val arguments = DryRunArguments(original, copy, ::lend)
    private val toProject = PathSwap(listOf(copy), root) { it }

    val projectFile = File(copy, original.name)

    fun shown(text: String): String = toProject.apply(text)

    fun args(id: String, args: JsonObject): JsonObject = arguments.map(id, args)

    private fun lend(path: String) {
        val source = File(root, path)
        if (!isLeftOut(path) || File(copy, path).exists() || !source.exists()) return
        source.walkTopDown().filter { it.isFile }.forEach { file ->
            val relative = file.relativeTo(root).path
            copyFile(relative)?.let { log("skate: dry run: could not copy $it") }
            lent[relative] = stamp(File(copy, relative))
        }
    }

    private fun isLeftOut(path: String) = LEFT_OUT.any { File(path).startsWith(File(it)) }

    private fun copyProject() {
        val folders = root.walkTopDown().onEnter { it == root || !isLeftOut(it.relativeTo(root).path) }
        val files = folders.mapNotNull { file ->
            val path = file.relativeTo(root).path
            if (file.isDirectory) File(copy, path).mkdirs()
            path.takeIf { file.isFile }
        }.toList()
        OUTPUTS.filter { File(root, it).isDirectory }.forEach { File(copy, it).mkdirs() }
        val failed = ConcurrentLinkedQueue<String>()
        files.parallelStream().forEach { path -> copyFile(path)?.let(failed::add) }
        if (failed.isNotEmpty()) {
            val names = failed.take(MAX_NAMED).joinToString()
            log("skate: dry run: runs without ${failed.size} file(s) it could not copy: $names")
        }
    }

    private fun copyFile(path: String): String? {
        val source = File(root, path)
        val target = File(copy, path)
        return try {
            target.parentFile.mkdirs()
            Files.copy(source.toPath(), target.toPath(), REPLACE_EXISTING, COPY_ATTRIBUTES)
            null
        } catch (e: IOException) {
            if (source.exists()) "$path ($e)" else null
        }
    }

    private fun keepOutputs() {
        OUTPUTS.flatMap { name -> File(copy, name).walkTopDown().filter { it.isFile } }.forEach { file ->
            val path = file.relativeTo(copy).path
            if (lent[path] == stamp(file)) return@forEach
            val target = File(root, path)
            try {
                target.parentFile.mkdirs()
                Files.move(file.toPath(), target.toPath(), REPLACE_EXISTING)
            } catch (e: IOException) {
                log("skate: dry run: could not keep the output ${target.path} ($e)")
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

    companion object {
        private const val PREFIX = "skate-dry-run"
        private const val ABANDONED_MILLIS = 24L * 60 * 60 * 1000
        private const val MAX_NAMED = 5
        private val OUTPUTS = listOf(ProjectLayout.BUILDS_DIR, CaptureOps.CAPTURES_DIR)
        private val LEFT_OUT = OUTPUTS + listOf(".git", "${ProjectLayout.HIDDEN_DIR}/play")

        fun of(projectFile: File, log: (String) -> Unit): DryRunCopy = try {
            val temp = createTempDirectory(PREFIX).toFile().canonicalFile
            deleteAbandoned(temp.parentFile)
            DryRunCopy(projectFile.absoluteFile.normalize(), temp, log).apply { copyProject() }
        } catch (e: IOException) {
            throw OpFailure("dry run: could not copy the project: ${e.message}").apply { initCause(e) }
        }

        private fun deleteAbandoned(tempFolder: File) {
            val before = System.currentTimeMillis() - ABANDONED_MILLIS
            tempFolder.listFiles { f -> f.isDirectory && f.name.startsWith(PREFIX) && f.lastModified() < before }
                .orEmpty().forEach { it.deleteRecursively() }
        }

        private fun stamp(file: File) = Stamp(file.length(), file.lastModified())
    }
}
