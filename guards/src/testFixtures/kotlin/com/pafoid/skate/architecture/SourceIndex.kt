package com.pafoid.skate.architecture

import java.io.File
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/**
 * One read of the repository per test JVM, shared by every guard: directory listings, file texts and their
 * [scanKotlinSource] split. On Windows each file open costs about a millisecond (the virus scanner sees it), and some
 * 40 guards each walked and read the same ~1,800 sources, so the opens were most of the guards' time. A guard reads
 * through this index rather than calling `readText`, `readLines` or `walkTopDown` itself.
 *
 * The guards only read the tree, so nothing is invalidated: a JVM sees the tree as it was when a guard first read it.
 */
@Suppress("TooManyFunctions") // test code: the rule skips src/test, where this helper used to live, not testFixtures
object SourceIndex {
    private val texts = ConcurrentHashMap<String, String>()
    private val scans = ConcurrentHashMap<String, KotlinSourceScan>()
    private val trees = ConcurrentHashMap<TreeKey, List<File>>()

    private data class TreeKey(val dir: File, val skip: Set<String>)

    private fun key(file: File): String = file.absoluteFile.normalize().path

    /** [file]'s text (UTF-8), read once. */
    fun text(file: File): String = texts.computeIfAbsent(key(file)) { file.readText() }

    /** [text] for a path. */
    fun text(path: Path): String = text(path.toFile())

    /** [file]'s lines as `File.readLines` gives them: a final line break ends the last line, it starts no empty one. */
    fun lines(file: File): List<String> = splitLines(text(file))

    /** [lines] for a path. */
    fun lines(path: Path): List<String> = lines(path.toFile())

    /** [file]'s [scanKotlinSource] split, computed once. */
    fun scan(file: File): KotlinSourceScan = scans.computeIfAbsent(key(file)) { scanKotlinSource(text(file)) }

    /** [scan] for a path. */
    fun scan(path: Path): KotlinSourceScan = scan(path.toFile())

    /** [scan]'s code: the source with comments and string literals blanked. */
    fun code(file: File): String = scan(file).code

    /** [code] for a path. */
    fun code(path: Path): String = code(path.toFile())

    /**
     * Every regular file under [dir], sorted by path, listed once. A directory under one already listed with the same
     * [skip] is served from that listing. [skip] names directories not entered below [dir] (`build`, `.gradle`).
     */
    fun files(dir: File, skip: Set<String> = emptySet()): List<File> {
        val root = dir.absoluteFile.normalize()
        val prefix = root.path + File.separator
        val ancestor = trees.entries.firstOrNull { (k, _) ->
            k.skip == skip && prefix.startsWith(k.dir.path + File.separator) &&
                skippedBetween(k.dir, root, skip).isEmpty()
        }
        return when {
            !root.isDirectory -> emptyList()
            ancestor != null -> ancestor.value.filter {
                it.path.startsWith(prefix) && skippedBetween(root, it.parentFile, skip).isEmpty()
            }
            else -> trees.computeIfAbsent(TreeKey(root, skip)) {
                root.walkTopDown().onEnter { it == root || it.name !in skip }
                    .filter { it.isFile }.sortedBy { it.path }.toList()
            }
        }
    }

    /** [files] for a path. */
    fun files(dir: Path, skip: Set<String> = emptySet()): List<Path> = files(dir.toFile(), skip).map { it.toPath() }

    /** [files] with the `.kt` extension. */
    fun kotlinFiles(dir: File, skip: Set<String> = emptySet()): List<File> =
        files(dir, skip).filter { it.extension == "kt" }

    /** [kotlinFiles] for a path. */
    fun kotlinFiles(dir: Path, skip: Set<String> = emptySet()): List<Path> =
        kotlinFiles(dir.toFile(), skip).map { it.toPath() }

    /** Reads [files] on parallel threads, so a guard reading a whole tree waits for the slowest open, not the sum. */
    fun preload(files: Collection<File>) {
        files.parallelStream().forEach { text(it) }
    }

    /** The directory names between [root] and [dir] that are in [skip]. */
    private fun skippedBetween(root: File, dir: File, skip: Set<String>): List<String> =
        dir.relativeTo(root).invariantSeparatorsPath.split('/').filter { it in skip }

    /** [text] split as `File.readLines` splits it. */
    fun splitLines(text: String): List<String> {
        val lines = text.lines()
        val endsWithBreak = text.isEmpty() || text.last() == '\n' || text.last() == '\r'
        return if (endsWithBreak) lines.dropLast(1) else lines
    }
}
