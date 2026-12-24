package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.ui.GAME_SETTINGS_FILE_NAME
import java.io.File
import java.io.IOException
import java.nio.file.AccessDeniedException
import java.nio.file.FileSystemException
import java.nio.file.Files

/** [file] belongs to the export being replaced and another program holds it, most often the exported game itself. */
class ExportInUseException(val file: File, cause: IOException) :
    IOException("${file.path} is in use", cause)

/** Another program, such as a virus scanner, kept [file] of the new export open for longer than the export waits. */
class ExportFileHeldException(val file: File, cause: IOException) :
    IOException("${file.path} is held by another program", cause) {
    val reason: String = when (cause) {
        is AccessDeniedException -> cause.reason ?: "access denied"
        is FileSystemException -> cause.reason ?: cause.javaClass.simpleName
        else -> cause.message.orEmpty()
    }
}

/** Tries a file operation again for about four seconds: Windows refuses it while another program reads the file. */
internal class FileRetry(private val pause: (Long) -> Unit) {
    fun <T> run(onWait: () -> Unit = {}, action: () -> T): T {
        for (delay in DELAYS_MS) {
            try {
                return action()
            } catch (_: IOException) {
                onWait()
                pause(delay)
            }
        }
        return action()
    }

    private companion object {
        val DELAYS_MS = listOf(50L, 100L, 200L, 400L, 800L, 1_200L, 1_500L)
    }
}

/**
 * The output folder [dir] while an export runs. The export writes everything to [staged], and [replace] swaps it in by
 * renames that are all undone when one fails, so [dir] holds either the previous export or the new one.
 *
 * ```
 * .skate-export/new/       the export being built; gone once it is in place
 * .skate-export/old/       the previous export, during the swap only
 * .skate-export/pack/      the pack that goes into the game jar
 * .skate-export/launcher/  jpackage's work folder
 * ```
 * [previousFiles] lists the paths in [dir] that earlier exports wrote; nothing else in [dir] is touched. [onWait] gets
 * the file another program holds, before each pause; it may throw [ExportCancelledException], which undoes the swap.
 */
internal class ExportFolder(
    private val dir: File,
    pause: (Long) -> Unit = Thread::sleep,
    private val onWait: (File) -> Unit = {},
    private val previousFiles: () -> List<String>,
) {
    private val retry = FileRetry(pause)
    private val work = File(dir, WORK_DIR)
    private val old = File(work, "old")
    private val existed = dir.exists()

    val staged = File(work, "new")
    val packDir = File(work, "pack")
    val launcherDir = File(work, "launcher")

    /** Throws [ExportInUseException] when the previous export could not be replaced now, before any long work. */
    fun open() {
        if (staged.exists() && old.exists()) restore(old, dir)
        retry.run({ onWait(work) }) { forceDelete(work) }
        staged.mkdirs()
        val moves = Moves()
        swap(moves) { setPreviousAside(moves) }
        moves.undo()?.let { throw it }
    }

    /** Copies [path] of the previous export to [staged], for a file the export updates instead of replacing. */
    fun carryOver(path: String) {
        File(dir, path).takeIf { it.isFile }?.copyTo(File(staged, path), overwrite = true)
    }

    fun replace() {
        val moves = Moves()
        swap(moves) {
            setPreviousAside(moves)
            bringIn(staged, dir, moves)
            retry.run { forceDelete(staged) }
        }
        SHARED_DIRS.map { File(dir, it) }.filter { it.isDirectory && it.list().isNullOrEmpty() }.forEach { it.delete() }
    }

    /** Keeps the work folder when it still holds files of the previous export; the next [open] puts them back. */
    fun close() {
        val stranded = staged.exists() && old.walkTopDown().any { it.isFile }
        if (!stranded) runCatching { retry.run { forceDelete(work) } }
        if (!existed) dir.delete()
    }

    private fun swap(moves: Moves, block: () -> Unit) {
        try {
            block()
        } catch (e: IOException) {
            moves.undo()?.let(e::addSuppressed)
            throw e
        } catch (e: ExportCancelledException) {
            moves.undo()?.let(e::addSuppressed)
            throw e
        }
    }

    private fun setPreviousAside(moves: Moves) {
        for (path in previousFiles()) {
            val file = File(dir, path)
            if (!file.exists()) continue
            try {
                moves.move(file, File(old, path), shown = file)
            } catch (e: IOException) {
                throw ExportInUseException(file, e)
            }
        }
    }

    private fun bringIn(from: File, to: File, moves: Moves) {
        for (file in from.listFiles().orEmpty()) {
            val target = File(to, file.name)
            when {
                isShared(file, target) -> bringIn(file, target, moves)
                target.exists() -> throw FileAlreadyExistsException(
                    target,
                    reason = "not made by an export; move it or choose another output folder",
                )
                else -> try {
                    moves.move(file, target, shown = target)
                } catch (e: IOException) {
                    throw ExportFileHeldException(target, e)
                }
            }
        }
    }

    private fun restore(from: File, to: File) {
        for (file in from.listFiles().orEmpty()) {
            val target = File(to, file.name)
            if (isShared(file, target)) {
                restore(file, target)
                continue
            }
            try {
                retry.run {
                    forceDelete(target)
                    Files.move(file.toPath(), target.toPath())
                }
            } catch (e: IOException) {
                throw ExportInUseException(target, e)
            }
        }
    }

    private fun isShared(file: File, target: File) = file.isDirectory && file.name in SHARED_DIRS && target.isDirectory

    private inner class Moves {
        private val done = ArrayDeque<Pair<File, File>>()

        fun move(from: File, to: File, shown: File) {
            rename(from, to) { onWait(shown) }
            done.addLast(from to to)
        }

        /** Undoes as much as it can and returns the first failure. */
        fun undo(): IOException? {
            var failure: IOException? = null
            while (done.isNotEmpty()) {
                val (from, to) = done.removeLast()
                try {
                    rename(to, from)
                } catch (e: IOException) {
                    failure?.addSuppressed(e) ?: run { failure = e }
                }
            }
            return failure
        }

        private fun rename(from: File, to: File, onWait: () -> Unit = {}) {
            to.parentFile.mkdirs()
            retry.run(onWait) { Files.move(from.toPath(), to.toPath()) }
        }
    }

    companion object {
        const val WORK_DIR = ".skate-export"

        /** Folders that can also hold files the export did not write. */
        private val SHARED_DIRS = setOf(FfmpegBundle.TOOLS_DIR, ServerExport.DIR)
    }
}

/** jpackage and jlink write some files read-only, and Windows refuses to delete those. Throws when something stays. */
internal fun forceDelete(file: File) {
    if (!file.exists()) return
    file.walkBottomUp().forEach {
        it.setWritable(true)
        it.delete()
    }
    if (file.exists()) throw IOException("Could not delete ${file.path}")
}

/**
 * The paths in [dir] that an export with [options] replaces, whatever target wrote them. A pack-only export refreshes
 * the data of an existing build, so it replaces only the pack.
 */
internal fun previousExportFiles(dir: File, projectName: String, options: ExportOptions): List<String> {
    val pack = listOf(
        AssetsPacker.BIN_FILE,
        AssetsPacker.MANIFEST_FILE,
        AssetsPacker.REPORT_FILE,
        GAME_SETTINGS_FILE_NAME,
        ProjectExporter.CREDITS_FILE,
    )
    if (options.target == ExportTarget.PACK_ONLY) return pack
    val name = JPackageLauncher.exeName(projectName)
    return buildList {
        addAll(pack)
        addAll(listOf(ProjectExporter.LAUNCHER, ProjectExporter.DEBUG_LAUNCHER))
        addAll(listOf(ProjectExporter.UNIX_LAUNCHER, ProjectExporter.GAME_JAR))
        addAll(listOf("$name.jar", "$name.exe"))
        addAll(launcherFiles(dir))
        addAll(FfmpegBundle.SHIPPED_NAMES.map { "${FfmpegBundle.TOOLS_DIR}/$it" })
        val server = listOf(ServerExport.JAR, ServerExport.WINDOWS_SCRIPT, ServerExport.UNIX_SCRIPT)
        addAll(server.map { "${ServerExport.DIR}/$it" })
        if (options.server) add("${ServerExport.DIR}/${ServerExport.PROPERTIES}")
        if (options.target != ExportTarget.ANDROID) addAll(listOf("$name.apk", "$name.aab", "$name-play-icon.png"))
    }.distinct()
}

/**
 * The jpackage launcher in [dir]. An `app` or `runtime` folder that no export wrote is left out; one that lost some of
 * its files is still recognised.
 */
private fun launcherFiles(dir: File): List<String> {
    val app = File(dir, JPackageLauncher.APP_DIR)
    val runtime = File(dir, JPackageLauncher.RUNTIME_DIR)
    val ownApp = listOf(JPackageLauncher.APP_MARKER, ProjectExporter.GAME_JAR).any { File(app, it).isFile }
    val ownRuntime = ownApp || listOf("release", "lib/modules", "bin/server/jvm.dll").any { File(runtime, it).isFile }
    if (!ownRuntime) return emptyList()
    val exes = dir.listFiles { f -> f.isFile && f.extension.equals("exe", ignoreCase = true) }.orEmpty()
    return listOfNotNull(app.takeIf { ownApp }, runtime).map { it.name } + exes.map { it.name }
}
